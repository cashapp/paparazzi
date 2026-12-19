/*
 * Copyright (C) 2019 Square, Inc.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package app.cash.paparazzi

import android.content.Context
import android.content.res.Resources
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup.LayoutParams
import androidx.annotation.LayoutRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.ComposeView
import com.android.ide.common.rendering.api.SessionParams.RenderingMode
import com.android.ide.common.resources.configuration.LocaleQualifier
import com.android.resources.ScreenOrientation.LANDSCAPE
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement
import java.util.Date

public class Paparazzi @JvmOverloads constructor(
  private val environment: Environment = detectEnvironment(),
  private val deviceConfig: DeviceConfig = DeviceConfig.NEXUS_5,
  private val theme: String = "android:Theme.Material.NoActionBar.Fullscreen",
  private val renderingMode: RenderingMode = RenderingMode.NORMAL,
  private val appCompatEnabled: Boolean = true,
  private val maxPercentDifference: Double = detectMaxPercentDifferenceDefault(),
  private val snapshotHandler: SnapshotHandler = determineHandler(maxPercentDifference),
  private val renderExtensions: Set<RenderExtension> = setOf(),
  private val supportsRtl: Boolean = false,
  private val showSystemUi: Boolean = false,
  private val useDeviceResolution: Boolean = false,
  private val ruleTags: Map<String, String> = emptyMap()
) : TestRule {
  private var validateAccessibility = false

  @Deprecated(
    "validateAccessibility is deprecated. " +
      "Use the AccessibilityRenderExtension for accessibility testing instead."
  )
  public constructor(
    environment: Environment = detectEnvironment(),
    deviceConfig: DeviceConfig = DeviceConfig.NEXUS_5,
    theme: String = "android:Theme.Material.NoActionBar.Fullscreen",
    renderingMode: RenderingMode = RenderingMode.NORMAL,
    appCompatEnabled: Boolean = true,
    maxPercentDifference: Double = detectMaxPercentDifferenceDefault(),
    snapshotHandler: SnapshotHandler = determineHandler(maxPercentDifference),
    renderExtensions: Set<RenderExtension> = setOf(),
    supportsRtl: Boolean = false,
    showSystemUi: Boolean = false,
    useDeviceResolution: Boolean = false,
    ruleTags: Map<String, String> = emptyMap(),
    validateAccessibility: Boolean = false
  ) : this(
    environment = environment,
    deviceConfig = deviceConfig,
    theme = theme,
    renderingMode = renderingMode,
    appCompatEnabled = appCompatEnabled,
    maxPercentDifference = maxPercentDifference,
    snapshotHandler = snapshotHandler,
    renderExtensions = renderExtensions,
    supportsRtl = supportsRtl,
    showSystemUi = showSystemUi,
    useDeviceResolution = useDeviceResolution,
    ruleTags = ruleTags
  ) {
    this.validateAccessibility = validateAccessibility
  }
  private lateinit var sdk: PaparazziSdk
  private lateinit var frameHandler: SnapshotHandler.FrameHandler
  private var testName: TestName? = null

  public val layoutInflater: LayoutInflater
    get() = sdk.layoutInflater

  public val resources: Resources
    get() = sdk.resources

  public val context: Context
    get() = sdk.context

  override fun apply(base: Statement, description: Description): Statement {
    return object : Statement() {
      override fun evaluate() {
        setup(testName = description.toTestName())
        try {
          base.evaluate()
        } finally {
          teardown()
        }
      }
    }
  }

  public fun prepare(description: Description) {
    testName = description.toTestName()
    sdk.prepare()
  }

  public fun setup(testName: TestName) {
    sdk = PaparazziSdk(
      environment = environment,
      deviceConfig = deviceConfig,
      theme = theme,
      renderingMode = renderingMode,
      appCompatEnabled = appCompatEnabled,
      renderExtensions = renderExtensions,
      supportsRtl = supportsRtl,
      showSystemUi = showSystemUi,
      validateAccessibility = validateAccessibility,
      onNewFrame = { frameHandler.handle(it) },
      useDeviceResolution = useDeviceResolution
    )
    sdk.setup()
    this.testName = testName
    sdk.prepare()
  }

  public fun teardown() {
    testName = null
    sdk.teardown()
    snapshotHandler.close()
  }

  @Deprecated("Please use teardown() instead.")
  public fun close() {
    testName = null
    sdk.teardown()
    snapshotHandler.close()
  }

  public fun <V : View> inflate(@LayoutRes layoutId: Int): V = sdk.inflate(layoutId)

  public fun snapshot(
    name: String? = null,
    tags: Map<String, String> = emptyMap(),
    composable: @Composable () -> Unit
  ) {
    createFrameHandler(name, tags = tags).use { handler ->
      frameHandler = handler
      sdk.snapshot(composable)
    }
  }

  @JvmOverloads
  public fun snapshot(
    view: View,
    name: String? = null,
    offsetMillis: Long = 0L,
    tags: Map<String, String> = emptyMap()
  ) {
    createFrameHandler(name, tags = tags).use { handler ->
      frameHandler = handler
      sdk.snapshot(view, offsetMillis)
    }
  }

  public fun gif(
    name: String? = null,
    start: Long = 0L,
    end: Long = 500L,
    fps: Int = 30,
    tags: Map<String, String> = emptyMap(),
    composable: @Composable () -> Unit
  ) {
    gif(
      view = ComposeView(context).apply {
        layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)
        setContent(composable)
      },
      name = name,
      start = start,
      end = end,
      fps = fps,
      tags = tags
    )
  }

  @JvmOverloads
  public fun gif(
    view: View,
    name: String? = null,
    start: Long = 0L,
    end: Long = 500L,
    fps: Int = 30,
    tags: Map<String, String> = emptyMap()
  ) {
    // Add one to the frame count so we get the last frame. Otherwise a 1 second, 60 FPS animation
    // our 60th frame will be at time 983 ms, and we want our last frame to be 1,000 ms. This gets
    // us 61 frames for a 1 second animation, 121 frames for a 2 second animation, etc.
    val durationMillis = (end - start).toInt()
    val frameCount = (durationMillis * fps) / 1000 + 1
    createFrameHandler(name, frameCount, fps, tags).use { handler ->
      frameHandler = handler
      sdk.gif(view, start, end, fps)
    }
  }

  public fun unsafeUpdateConfig(
    deviceConfig: DeviceConfig? = null,
    theme: String? = null,
    renderingMode: RenderingMode? = null
  ): Unit = sdk.unsafeUpdateConfig(deviceConfig, theme, renderingMode)

  private fun createFrameHandler(
    name: String? = null,
    frameCount: Int = 1,
    fps: Int = -1,
    tags: Map<String, String>
  ): SnapshotHandler.FrameHandler {
    val snapshot = Snapshot(
      name = name,
      testName = testName!!,
      timestamp = Date(),
      tags = buildMap {
        putAll(tags)
        putAll(ruleTags)
        addTagsFromDeviceConfig()
      }
    )
    return snapshotHandler.newFrameHandler(snapshot, frameCount, fps)
  }

  private fun MutableMap<String, String>.addTagsFromDeviceConfig() {
    if (deviceConfig.locale != null) {
      put("locale", LocaleQualifier.getQualifier(deviceConfig.locale).value)
    }
    if (deviceConfig.orientation == LANDSCAPE) {
      put("orientation", "landscape")
    } else {
      put("orientation", "portrait")
    }
  }

  private fun Description.toTestName(): TestName {
    val fullQualifiedName = className
    val packageName = fullQualifiedName.substringBeforeLast('.', missingDelimiterValue = "")
    val className = fullQualifiedName.substringAfterLast('.')
    return TestName(packageName, className, methodName)
  }

  private companion object {
    private val isVerifying: Boolean =
      System.getProperty("paparazzi.test.verify")?.toBoolean() == true

    private fun determineHandler(maxPercentDifference: Double): SnapshotHandler =
      if (isVerifying) {
        SnapshotVerifier(maxPercentDifference)
      } else {
        HtmlReportWriter(maxPercentDifference = maxPercentDifference)
      }
  }
}
