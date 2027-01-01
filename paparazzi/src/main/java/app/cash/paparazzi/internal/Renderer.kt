/*
 * Copyright (C) 2016 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package app.cash.paparazzi.internal

import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Environment
import app.cash.paparazzi.Flags
import app.cash.paparazzi.Paparazzi
import app.cash.paparazzi.getFieldReflectively
import app.cash.paparazzi.internal.resources.LocalizedResources
import app.cash.paparazzi.internal.resources.ProjectResourceRepository
import app.cash.paparazzi.setStaticValue
import com.android.layoutlib.bridge.Bridge
import com.android.layoutlib.bridge.android.RenderParamsFlags
import com.android.layoutlib.bridge.impl.DelegateManager
import java.io.Closeable
import java.io.File
import java.nio.file.Paths
import java.util.Locale
import java.util.concurrent.Executors

/** View rendering. */
internal class Renderer(
  private val environment: Environment,
  private val layoutlibCallback: PaparazziCallback,
  private val logger: PaparazziLogger
) : Closeable {
  private var bridge: Bridge? = null
  private lateinit var sessionParamsBuilder: SessionParamsBuilder

  /** Initialize the bridge and the resource maps. */
  fun prepare(): SessionParamsBuilder {
    val layoutlibResourcesRoot = System.getProperty("paparazzi.layoutlib.resources.root")
      ?: throw RuntimeException("Missing system property for 'paparazzi.layoutlib.resources.root'")
    val layoutlibResDir = File("$layoutlibResourcesRoot/res")

    // The framework and each library load into independent repositories, so they load side by
    // side. Libraries are collected in their original order, which decides which one's resources
    // take precedence.
    val loader = Executors.newFixedThreadPool(RESOURCE_LOADING_THREADS) { runnable ->
      Thread(runnable, "Paparazzi-Resources").apply { isDaemon = true }
    }
    val resources = try {
      LocalizedResources.load(
        frameworkResourceDirectory = layoutlibResDir.toPath(),
        libraryResourceDirectories = environment.libraryResourceDirs.map { Paths.get(it) },
        executor = loader
      ) {
        ProjectResourceRepository.create(
          resourceDirectories = environment.localResourceDirs.map { File(it) },
          moduleResourceDirectories = environment.moduleResourceDirs.map { File(it) }
        )
      }
    } finally {
      loader.shutdownNow()
    }

    sessionParamsBuilder = SessionParamsBuilder(
      layoutlibCallback = layoutlibCallback,
      logger = logger,
      resources = resources,
      assetRepository = PaparazziAssetRepository(
        assetDirs = environment.allModuleAssetDirs + environment.libraryAssetDirs
      )
    )
      .plusFlag(RenderParamsFlags.FLAG_DO_NOT_RENDER_ON_CREATE, true)
      .plusFlag(RenderParamsFlags.FLAG_KEY_DISABLE_BITMAP_CACHING, true)
      .withTheme("AppTheme", true)

    val layoutlibRuntimeRoot = System.getProperty("paparazzi.layoutlib.runtime.root")
      ?: throw RuntimeException("Missing system property for 'paparazzi.layoutlib.runtime.root'")
    val buildProp = File(layoutlibRuntimeRoot, "build.prop")
    val platformDataDir = File(layoutlibRuntimeRoot, "data")
    val fontLocation = File(platformDataDir, "fonts")
    val icuLocation = File(platformDataDir, "icu" + File.separator + "icudt78l.dat")
    val keyboardLocation = File(platformDataDir, "keyboards" + File.separator + "Generic.kcm")
    val nativeLibLocation = File(platformDataDir, getNativeLibDir())
    val hyphenDataLocation = File(platformDataDir, "hyphen-data")
    val attrs = File(layoutlibResDir, "values" + File.separator + "attrs.xml")
    val systemProperties = DeviceConfig.loadProperties(buildProp) + mapOf(
      // We want Choreographer.USE_FRAME_TIME to be false so it uses System_Delegate.nanoTime()
      "debug.choreographer.frametime" to "false"
    )
    bridge = Bridge().apply {
      check(
        init(
          systemProperties,
          fontLocation,
          nativeLibLocation.path,
          icuLocation.path,
          hyphenDataLocation.path,
          arrayOf(keyboardLocation.path),
          DeviceConfig.getEnumMap(attrs),
          logger
        )
      ) { "Failed to init Bridge." }
    }
    configureBuildProperties()
    Bridge.getLock()
      .lock()
    try {
      Bridge.setLog(logger)
    } finally {
      Bridge.getLock()
        .unlock()
    }

    return sessionParamsBuilder
  }

  private fun configureBuildProperties() {
    val classLoader = Paparazzi::class.java.classLoader
    val buildClass = try {
      classLoader.loadClass("android.os.Build")
    } catch (e: ClassNotFoundException) {
      // Project unit tests don't load Android platform code
      return
    }
    val originalBuildClass = try {
      classLoader.loadClass("android.os._Original_Build")
    } catch (e: ClassNotFoundException) {
      // Project unit tests don't load Android platform code
      return
    }

    buildClass.fields.forEach {
      try {
        val originalField = originalBuildClass.getField(it.name)
        buildClass.getFieldReflectively(it.name).setStaticValue(originalField.get(null))
      } catch (e: NoSuchFieldException) {
        // android.os._Original_Build from layoutlib doesn't have this field, it's probably new.
        // Just ignore it and keep the value in android.os.Build
      }
    }

    buildClass.classes.forEach { inner ->
      val originalInnerClass = originalBuildClass.classes.single { it.simpleName == inner.simpleName }
      inner.fields.forEach {
        try {
          val originalField = originalInnerClass.getField(it.name)
          inner.getFieldReflectively(it.name).setStaticValue(originalField.get(null))
        } catch (e: NoSuchFieldException) {
          // android.os._Original_Build from layoutlib doesn't have this field, it's probably new.
          // Just ignore it and keep the value in android.os.Build
        }
      }
    }
  }

  private fun getNativeLibDir(): String {
    val osName = System.getProperty("os.name").lowercase(Locale.US)
    val osLabel = when {
      osName.startsWith("windows") -> "win"
      osName.startsWith("mac") -> {
        val osArch = System.getProperty("os.arch").lowercase(Locale.US)
        if (osArch.startsWith("x86")) "mac" else "mac-arm"
      }
      else -> "linux"
    }
    return "$osLabel/lib64"
  }

  override fun close() {
    bridge = null

    Gc.gc()

    dumpDelegates()
  }

  fun dumpDelegates() {
    if (System.getProperty(Flags.DEBUG_LINKED_OBJECTS) != null) {
      println("Objects still linked from the DelegateManager:")
      DelegateManager.dump(System.out)
    }
  }

  private companion object {
    private val RESOURCE_LOADING_THREADS = Runtime.getRuntime().availableProcessors().coerceIn(1, 8)
  }
}
