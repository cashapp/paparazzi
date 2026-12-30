/*
 * Copyright (C) 2019 Square, Inc.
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
package app.cash.paparazzi.gradle

import app.cash.paparazzi.gradle.instrumentation.ResourcesCompatVisitorFactory
import app.cash.paparazzi.gradle.reporting.DiffImage
import app.cash.paparazzi.gradle.reporting.PaparazziTestReporter
import app.cash.paparazzi.gradle.utils.artifactViewFor
import app.cash.paparazzi.gradle.utils.capitalize
import app.cash.paparazzi.gradle.utils.relativize
import com.android.build.api.artifact.ScopedArtifact
import com.android.build.api.dsl.AndroidSourceSet
import com.android.build.api.dsl.CommonExtension
import com.android.build.api.dsl.KotlinMultiplatformAndroidHostTestCompilation
import com.android.build.api.instrumentation.FramesComputationMode
import com.android.build.api.instrumentation.InstrumentationScope
import com.android.build.api.variant.AndroidComponentsExtension
import com.android.build.api.variant.ApplicationAndroidComponentsExtension
import com.android.build.api.variant.Component
import com.android.build.api.variant.DynamicFeatureAndroidComponentsExtension
import com.android.build.api.variant.HasHostTests
import com.android.build.api.variant.HasHostTestsBuilder
import com.android.build.api.variant.HasUnitTest
import com.android.build.api.variant.HostTestBuilder
import com.android.build.api.variant.KotlinMultiplatformAndroidComponentsExtension
import com.android.build.api.variant.LibraryAndroidComponentsExtension
import com.android.build.api.variant.ScopedArtifacts
import com.android.builder.model.Version.ANDROID_GRADLE_PLUGIN_VERSION
import org.gradle.api.DefaultTask
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.Task
import org.gradle.api.artifacts.Dependency
import org.gradle.api.artifacts.component.ProjectComponentIdentifier
import org.gradle.api.artifacts.type.ArtifactTypeDefinition
import org.gradle.api.artifacts.type.ArtifactTypeDefinition.ARTIFACT_TYPE_ATTRIBUTE
import org.gradle.api.attributes.Attribute
import org.gradle.api.file.Directory
import org.gradle.api.file.FileCollection
import org.gradle.api.internal.artifacts.transform.UnzipTransform
import org.gradle.api.internal.tasks.testing.report.TestReporter
import org.gradle.api.logging.LogLevel.LIFECYCLE
import org.gradle.api.provider.Provider
import org.gradle.api.provider.ProviderFactory
import org.gradle.api.reporting.ReportingExtension
import org.gradle.api.tasks.Delete
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.SourceSet.TEST_SOURCE_SET_NAME
import org.gradle.api.tasks.TaskProvider
import org.gradle.api.tasks.options.Option
import org.gradle.api.tasks.testing.AbstractTestTask
import org.gradle.api.tasks.testing.Test
import org.gradle.internal.operations.BuildOperationExecutor
import org.gradle.internal.operations.BuildOperationRunner
import org.gradle.internal.os.OperatingSystem
import org.gradle.language.base.plugins.LifecycleBasePlugin.VERIFICATION_GROUP
import org.gradle.util.GradleVersion
import org.gradle.process.CommandLineArgumentProvider
import org.gradle.work.DisableCachingByDefault
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.plugin.KotlinSourceSet
import java.util.Locale
import javax.inject.Inject
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

@Suppress("unused")
public class PaparazziPlugin @Inject constructor(
  private val providerFactory: ProviderFactory,
  private val buildOperationRunner: BuildOperationRunner,
  private val buildOperationExecutor: BuildOperationExecutor
) : Plugin<Project> {
  override fun apply(project: Project) {
    if (reportType == ReportType.NATIVE &&
      GradleVersion.current() < MIN_NATIVE_REPORT_GRADLE_VERSION
    ) {
      error(
        "app.cash.paparazzi.reportType=native requires Gradle " +
          "${MIN_NATIVE_REPORT_GRADLE_VERSION.version} or later. " +
          "Current Gradle version: ${GradleVersion.current().version}."
      )
    }

    val supportedPlugins = listOf(
      "com.android.application",
      "com.android.library",
      "com.android.dynamic-feature",
      ANDROID_KOTLIN_MULTIPLATFORM_LIBRARY_PLUGIN
    )
    project.afterEvaluate {
      check(supportedPlugins.any { project.plugins.hasPlugin(it) }) {
        "One of ${supportedPlugins.joinToString(", ")} must be applied for Paparazzi to work properly."
      }
    }

    supportedPlugins.forEach { plugin ->
      project.plugins.withId(plugin) {
        val androidComponents = project.extensions.getByType(AndroidComponentsExtension::class.java)
        when (androidComponents) {
          is LibraryAndroidComponentsExtension,
          is ApplicationAndroidComponentsExtension,
          is DynamicFeatureAndroidComponentsExtension,
          is KotlinMultiplatformAndroidComponentsExtension -> Unit
          // exhaustive to avoid potential breaking changes in future AGP releases
          else -> error("${androidComponents.javaClass.name} from $plugin is not supported in Paparazzi")
        }
        project.setupPaparazzi(androidComponents)
      }
    }
  }

  private fun Project.setupPaparazzi(extension: AndroidComponentsExtension<*, *, *>) {
    val isMultiplatformProject: Boolean = extension is KotlinMultiplatformAndroidComponentsExtension ||
      project.plugins.hasPlugin(KOTLIN_MULTIPLATFORM_PLUGIN)
    addTestDependency()

    val layoutlibNativeRuntimeFileCollection = project.setupLayoutlibRuntimeDependency()
    val layoutlibResourcesFileCollection = project.setupLayoutlibResourcesDependency()

    // Create anchor tasks for all variants.
    val verifyVariants = project.tasks.register("verifyPaparazzi") {
      it.group = VERIFICATION_GROUP
      it.description = "Run screenshot tests for all variants"
    }
    val recordVariants = project.tasks.register("recordPaparazzi") {
      it.group = VERIFICATION_GROUP
      it.description = "Record golden images for all variants"
    }
    val cleanRecordVariants = project.tasks.register("cleanRecordPaparazzi") {
      it.group = VERIFICATION_GROUP
      it.description = "Clean and record golden images for all variants"
    }
    val deleteVariants = project.tasks.register("deletePaparazziSnapshots") {
      it.group = VERIFICATION_GROUP
      it.description = "Delete all golden images"
    }

    val screenshotSourceSetEnabled = isScreenshotSourceSetEnabled()
    if (screenshotSourceSetEnabled) {
      // The ScreenshotTest host-test *builder* exists regardless of AGP's flag, but the underlying
      // `screenshotTest` source set does not; enabling the builder without it makes AGP throw an
      // opaque NPE while creating test components. Check the flag directly so the fix is obvious.
      check(isAgpScreenshotTestEnabled()) {
        "'$ENABLE_SCREENSHOT_SOURCE_SET_PROPERTY=true' requires AGP's screenshot-test source set, " +
          "which is still experimental. Add '$AGP_SCREENSHOT_TEST_PROPERTY=true' to your " +
          "gradle.properties to enable it."
      }
      extension.beforeVariants { builder ->
        (builder as? HasHostTestsBuilder)
          ?.hostTests
          ?.get(HostTestBuilder.SCREENSHOT_TEST_TYPE)
          ?.enable = true
      }
    }

    extension.onVariants { variant ->
      val variantSlug = variant.name.capitalize()

      val projectDirectory = project.layout.projectDirectory
      val buildDirectory = project.layout.buildDirectory
      val gradleUserHomeDir = project.gradle.gradleUserHomeDir

      // AGP generates a library's unit test R classes from the unit test runtime classpath, but an
      // app's unit tests use the app's own R classes. Resources must come from the same classpath.
      // https://android.googlesource.com/platform/tools/base/+/0006f44d194daa397f100b5185a99a63a60a1d43/build-system/gradle-core/src/main/java/com/android/build/api/component/impl/features/AndroidResourcesCreationConfigImpl.kt#135
      val resourceClasspath = when (extension) {
        is LibraryAndroidComponentsExtension,
        is KotlinMultiplatformAndroidComponentsExtension -> testVariant.runtimeConfiguration
        else -> variant.runtimeConfiguration
      }
      // A library's unit test classpath includes the library itself, whose resources are local.
      val currentProject = project.buildTreePath
      val dependencies = ResourceDependencies(resourceClasspath) {
        it !is ProjectComponentIdentifier || it.buildTreePath != currentProject
      }
      val sources = AndroidVariantSources(variant, dependencies)

      val writeResourcesTask = project.tasks.register(
        "preparePaparazzi${variantSlug}Resources",
        PrepareResourcesTask::class.java
      ) { task ->
        val nonTransitiveRClassEnabled =
          project.providers.gradleProperty("android.nonTransitiveRClass").orNull?.toBoolean() ?: true
        val gradleHomeDir = projectDirectory.dir(project.gradle.gradleUserHomeDir.path)

        task.packageName.set(variant.namespace)
        task.artifactFiles.from(sources.packageAwareArtifactFiles)
        task.nonTransitiveRClassEnabled.set(nonTransitiveRClassEnabled)
        task.targetSdkVersion.set(targetSdk())
        task.projectResourceDirs.set(sources.localResourceDirs.relativize(projectDirectory))
        task.moduleResourceDirs.set(sources.moduleResourceDirs.relativize(projectDirectory))
        task.aarExplodedDirs.set(sources.aarExplodedDirs.relativize(gradleHomeDir))
        task.projectAssetDirs.set(sources.localAssetDirs.relativize(projectDirectory))
        task.projectAssetDirs.addAll(sources.moduleAssetDirs.relativize(projectDirectory))
        task.aarAssetDirs.set(sources.aarAssetDirs.relativize(gradleHomeDir))
        task.paparazziResources.set(buildDirectory.file("intermediates/paparazzi/${variant.name}/resources.json"))
      }

      /**
       * Wires Paparazzi into a single host-test component of [variant].
       *
       * [taskSuffix] is `UnitTest` for the unit-test component and `ScreenshotTest` for the
       * isolated `src/screenshotTest` component, yielding `recordPaparazziDebugUnitTest` and
       * `recordPaparazziDebugScreenshotTest` respectively. The unqualified `recordPaparazziDebug` /
       * `verifyPaparazziDebug` tasks are registered separately as anchors over both.
       *
       * [outputName] keys report and failure directories. It is the bare variant name for the
       * unit-test component so it keeps its historical `paparazzi/debug` output locations.
       */
      fun configureHostTest(
        component: Component,
        taskSuffix: String,
        outputName: String,
        testTaskName: String
      ): HostTestTasks {
        val slug = "$variantSlug$taskSuffix"
        val componentName = component.name
        val snapshotOutputDir = snapshotDir(component)
        val reportOutputDir = project.extensions.getByType(ReportingExtension::class.java)
          .baseDirectory.dir("paparazzi/$outputName")
        val failureDir = buildDirectory.dir("paparazzi/failures/$outputName")

        val deleteVariantSnapshot =
          project.tasks.register("delete${slug}PaparazziSnapshots", Delete::class.java) {
            it.group = VERIFICATION_GROUP
            it.description = "Delete all golden images for variant '$slug'"
            val files = project.fileTree(snapshotOutputDir) { tree ->
              tree.include("**/*.png")
              tree.include("**/*.mov")
            }
            it.delete(files)
          }
        deleteVariants.configure { it.dependsOn(deleteVariantSnapshot) }

        // AGP < 9 does not fully initialize ASM instrumentation for Android KMP variants, causing
        // `lateinit property visitorFactory has not been initialized` during configuration.
        // This transform is a best-effort fix for ResourcesCompat font loading, so skip it for KMP
        // projects until AGP 9+.
        val componentInstrumentation = component.instrumentation
        componentInstrumentation.transformClassesWith(
          ResourcesCompatVisitorFactory::class.java,
          InstrumentationScope.ALL
        ) { }
        componentInstrumentation.setAsmFramesComputationMode(
          FramesComputationMode.COMPUTE_FRAMES_FOR_INSTRUMENTED_METHODS
        )

        val testTasks = project.tasks.named { it == testTaskName }
        testTasks.configureEach {
          it.dependsOn(writeResourcesTask)
          it.mustRunAfter(deleteVariantSnapshot)
        }

        val recordTaskProvider = project.tasks.register("recordPaparazzi$slug", PaparazziTask::class.java) {
          it.group = VERIFICATION_GROUP
          it.description = "Record golden images for '$componentName'"
        }
        val cleanRecordTaskProvider = project.tasks.register("cleanRecordPaparazzi$slug") {
          it.group = VERIFICATION_GROUP
          it.description = "Clean and record golden images for '$componentName'"
          it.dependsOn(deleteVariantSnapshot, recordTaskProvider)
        }
        val verifyTaskProvider = project.tasks.register("verifyPaparazzi$slug", PaparazziTask::class.java) {
          it.group = VERIFICATION_GROUP
          it.description = "Run screenshot tests for '$componentName'"
        }

        val isRecordRun = project.objects.property(Boolean::class.java)
        val isVerifyRun = project.objects.property(Boolean::class.java)

        project.gradle.taskGraph.whenReady { graph ->
          isRecordRun.set(recordTaskProvider.map { graph.hasTask(it) })
          isVerifyRun.set(verifyTaskProvider.map { graph.hasTask(it) })
        }

        val overwriteOnMaxPercentDifferenceProvider = project.overwriteOnMaxPercentDifferenceProvider()
        val paparazziGradlePropertiesProvider =
          project.providers.gradlePropertiesPrefixedBy("app.cash.paparazzi")
        val testTaskProvider = testTasks.withType(Test::class.java)
        testTaskProvider.configureEach { test ->
          val localResourceDirs = sources.localResourceDirs ?: providerFactory.provider { emptyList() }
          val localAssetDirs = sources.localAssetDirs ?: providerFactory.provider { emptyList() }

          when (reportType) {
            ReportType.LEGACY -> {
              test.setTestReporter(
                PaparazziTestReporter(
                  buildOperationRunner = buildOperationRunner,
                  buildOperationExecutor = buildOperationExecutor,
                  diffRegistryFactory = createDiffRegistryFactory(failureDir, isVerifyRun)
                )
              )
              test.systemProperties["paparazzi.reportType"] = "legacy"
            }
            ReportType.NATIVE -> {
              // Paparazzi's wrappers delegate to these engines, so excluding the real ones keeps
              // tests from being discovered twice.
              val engineIds = nativeReportFrameworks.map { it.engineId }.toTypedArray()
              test.useJUnitPlatform { it.excludeEngines(*engineIds) }
              test.systemProperties["paparazzi.reportType"] = "native"
            }
          }

          // Absolute paths passed via `systemProperties` (an @Input) would pollute the build-cache
          // key and break relocatability. Supply them as @Internal JVM args instead (#1874); task
          // content is tracked separately via the path-sensitive file inputs below.
          val pathSystemProperties = project.objects.mapProperty(String::class.java, String::class.java)
          pathSystemProperties.put(
            "paparazzi.test.resources",
            writeResourcesTask.flatMap { it.paparazziResources.asFile }.map { it.path }
          )
          pathSystemProperties.put("paparazzi.project.dir", projectDirectory.toString())
          pathSystemProperties.put("paparazzi.build.dir", buildDirectory.map { it.toString() })
          pathSystemProperties.put("paparazzi.report.dir", reportOutputDir.map { it.toString() })
          pathSystemProperties.put("paparazzi.artifacts.cache.dir", gradleUserHomeDir.path)
          test.jvmArgumentProviders.add(PaparazziSystemPropertiesArgumentProvider(pathSystemProperties))

          test.inputs.property("paparazzi.test.record", isRecordRun)
          test.inputs.property("paparazzi.test.verify", isVerifyRun)
          test.inputs.property("paparazzi.gradleProperties", paparazziGradlePropertiesProvider)
          test.inputs.property("paparazzi.layoutlib.version", NATIVE_LIB_VERSION)

          // Source dirs catch in-place content edits. PrepareResourcesTask tracks paths only and
          // its JSON output is byte-identical when contents change, so it can't invalidate the test.
          test.inputs.files(localResourceDirs)
            .withPropertyName("paparazzi.localResourceDirs")
            .withPathSensitivity(PathSensitivity.RELATIVE)
          test.inputs.files(sources.moduleResourceDirs)
            .withPropertyName("paparazzi.moduleResourceDirs")
            .withPathSensitivity(PathSensitivity.RELATIVE)
          test.inputs.files(sources.aarExplodedDirs)
            .withPropertyName("paparazzi.aarResourceDirs")
            .withPathSensitivity(PathSensitivity.RELATIVE)
          test.inputs.files(localAssetDirs)
            .withPropertyName("paparazzi.localAssetDirs")
            .withPathSensitivity(PathSensitivity.RELATIVE)
          test.inputs.files(sources.moduleAssetDirs)
            .withPropertyName("paparazzi.moduleAssetDirs")
            .withPathSensitivity(PathSensitivity.RELATIVE)
          test.inputs.files(sources.aarAssetDirs)
            .withPropertyName("paparazzi.aarAssetDirs")
            .withPathSensitivity(PathSensitivity.RELATIVE)

          // Declared so Test Distribution ships the file (#1790); also catches path-structure changes.
          test.inputs.file(writeResourcesTask.flatMap { it.paparazziResources })
            .withPropertyName("paparazzi.test.resources")
            .withPathSensitivity(PathSensitivity.NONE)

          test.inputs.dir(snapshotOutputDir.presentWhen(isVerifyRun))
            .withPropertyName("paparazzi.snapshot.input.dir")
            .withPathSensitivity(PathSensitivity.RELATIVE)
            .optional()

          test.outputs.dir(snapshotOutputDir.presentWhen(isRecordRun))
            .withPropertyName("paparazzi.snapshots.output.dir")
            .optional()

          test.outputs.dir(reportOutputDir).withPropertyName("paparazzi.report.dir")
          test.outputs.dir(failureDir)
            .withPropertyName("paparazzi.failures.dir")
            .optional()

          test.doFirst {
            if (isVerifyRun.get()) failureDir.get().asFile.deleteRecursively()
            // Note: these are lazy properties that are not resolvable in the Gradle configuration phase.
            // They need special handling, so they're added as inputs.property above, and systemProperty here.
            test.systemProperties.putAll(paparazziGradlePropertiesProvider.get())
            test.systemProperties["paparazzi.layoutlib.runtime.root"] =
              layoutlibNativeRuntimeFileCollection.singleFile.absolutePath
            test.systemProperties["paparazzi.layoutlib.resources.root"] =
              layoutlibResourcesFileCollection.singleFile.absolutePath
            test.systemProperties["paparazzi.test.record"] = isRecordRun.get()
            test.systemProperties["paparazzi.test.record.overwriteOnMaxPercentDifference"] =
              overwriteOnMaxPercentDifferenceProvider.orNull == "true"
            test.systemProperties["paparazzi.test.verify"] = isVerifyRun.get()
            test.systemProperties["paparazzi.snapshot.dir"] = snapshotOutputDir.get().asFile.absolutePath
            test.systemProperties["paparazzi.failures.dir"] = failureDir.get().asFile.absolutePath
          }

          test.doLast {
            val uri = reportOutputDir.get().asFile.toPath().resolve("index.html").toUri()
            test.logger.log(LIFECYCLE, "See the Paparazzi report at: $uri")
          }
        }

        recordTaskProvider.configure { it.dependsOn(testTaskProvider) }
        verifyTaskProvider.configure { it.dependsOn(testTaskProvider) }

        return HostTestTasks(
          record = recordTaskProvider,
          cleanRecord = cleanRecordTaskProvider,
          verify = verifyTaskProvider,
          delete = deleteVariantSnapshot
        )
      }

      val hostTestTasks = mutableListOf<HostTestTasks>()

      val unitTest = (variant as? HasUnitTest)?.unitTest
      if (unitTest != null) {
        hostTestTasks += configureHostTest(
          component = unitTest,
          taskSuffix = if (screenshotSourceSetEnabled) "UnitTest" else "",
          outputName = variant.name,
          testTaskName = "test${unitTest.name.capitalize()}"
        )
      }

      val screenshotTest = if (screenshotSourceSetEnabled) {
        (variant as? HasHostTests)?.hostTests?.get(HostTestBuilder.SCREENSHOT_TEST_TYPE)
      } else {
        null
      }
      if (screenshotTest != null) {
        val testTaskName = registerScreenshotTestTask(extension, screenshotTest).name
        hostTestTasks += configureHostTest(
          component = screenshotTest,
          taskSuffix = "ScreenshotTest",
          outputName = "${variant.name}ScreenshotTest",
          testTaskName = testTaskName
        )
      }

      if (hostTestTasks.isEmpty()) return@onVariants
      if (!screenshotSourceSetEnabled) {
        val unitTasks = hostTestTasks.single()
        recordVariants.configure { it.dependsOn(unitTasks.record) }
        cleanRecordVariants.configure { it.dependsOn(unitTasks.cleanRecord) }
        verifyVariants.configure { it.dependsOn(unitTasks.verify) }
        return@onVariants
      }

      // Anchors over every host-test component of the variant: always the unit-test source set,
      // plus `src/screenshotTest` when that opt-in is enabled. These keep the historical
      // `recordPaparazziDebug` / `verifyPaparazziDebug` entry points working while the per-source-set
      // tasks stay individually addressable.
      val recordVariant = project.tasks.register("recordPaparazzi$variantSlug", PaparazziTask::class.java) {
        it.group = VERIFICATION_GROUP
        it.description = "Record golden images for variant '${variant.name}'"
        it.dependsOn(hostTestTasks.map(HostTestTasks::record))
      }
      recordVariants.configure { it.dependsOn(recordVariant) }

      val cleanRecordVariant = project.tasks.register("cleanRecordPaparazzi$variantSlug") {
        it.group = VERIFICATION_GROUP
        it.description = "Clean and record golden images for variant '${variant.name}'"
        it.dependsOn(hostTestTasks.map(HostTestTasks::cleanRecord))
      }
      cleanRecordVariants.configure { it.dependsOn(cleanRecordVariant) }

      val verifyVariant = project.tasks.register("verifyPaparazzi$variantSlug", PaparazziTask::class.java) {
        it.group = VERIFICATION_GROUP
        it.description = "Run screenshot tests for variant '${variant.name}'"
        it.dependsOn(hostTestTasks.map(HostTestTasks::verify))
      }
      verifyVariants.configure { it.dependsOn(verifyVariant) }

      project.tasks.register("delete${variantSlug}PaparazziSnapshots") {
        it.group = VERIFICATION_GROUP
        it.description = "Delete all golden images for variant '${variant.name}'"
        it.dependsOn(hostTestTasks.map(HostTestTasks::delete))
      }
    }
  }

  /**
   * AGP compiles `src/screenshotTest` as its own host-test component but, unlike the unit-test
   * component, never creates a task to execute it — that is left to whichever screenshot tool owns
   * the source set. This registers the missing JVM [Test] task, wired to the component's own
   * compiled classes and runtime classpath, so Paparazzi tests are fully isolated from the
   * project's unit tests while still getting standard Gradle JUnit XML and HTML reporting.
   */
  private fun Project.registerScreenshotTestTask(
    extension: AndroidComponentsExtension<*, *, *>,
    component: Component
  ): TaskProvider<Test> {
    val componentSlug = component.name.capitalize()
    val taskName = "test$componentSlug"

    val projectClasses =
      tasks.register("paparazzi${componentSlug}ProjectClasses", ScopedClassesTask::class.java)
    val runtimeClasses =
      tasks.register("paparazzi${componentSlug}RuntimeClasses", ScopedClassesTask::class.java)

    component.artifacts.forScope(ScopedArtifacts.Scope.PROJECT)
      .use(projectClasses)
      .toGet(ScopedArtifact.CLASSES, { it.jars }, { it.dirs })
    component.artifacts.forScope(ScopedArtifacts.Scope.ALL)
      .use(runtimeClasses)
      .toGet(ScopedArtifact.CLASSES, { it.jars }, { it.dirs })

    return tasks.register(taskName, Test::class.java) { test ->
      test.group = VERIFICATION_GROUP
      test.description = "Run Paparazzi tests for '${component.name}'"
      test.dependsOn(projectClasses, runtimeClasses)
      test.testClassesDirs = files(projectClasses.flatMap { it.dirs })
      // AGP only puts android.jar on the unit-test runtime classpath, so add it here too, or
      // layoutlib-adjacent code fails with NoClassDefFoundError on android.* classes. It must be
      // the mockable jar rather than the raw SDK stub: the stub reports `Build.VERSION.SDK_INT` as
      // 0, which sends androidx down pre-API-29 code paths and breaks e.g. font loading.
      test.classpath = files(
        runtimeClasses.flatMap { it.jars },
        runtimeClasses.flatMap { it.dirs },
        mockableAndroidJar(extension)
      )
      test.useJUnit()
    }
  }

  /** Resolves android.jar through AGP's globally-registered mockable-jar transform. */
  private fun Project.mockableAndroidJar(extension: AndroidComponentsExtension<*, *, *>): FileCollection {
    val configuration = configurations.maybeCreate("paparazziMockableAndroidJar")
    configuration.isCanBeConsumed = false
    configuration.isCanBeResolved = true
    if (configuration.dependencies.isEmpty()) {
      dependencies.add(configuration.name, files(extension.sdkComponents.bootClasspath))
    }
    val returnDefaultValues = extensions
      .findByType(CommonExtension::class.java)
      ?.testOptions?.unitTests?.isReturnDefaultValues == true
    return configuration.incoming.artifactView { view ->
      view.attributes.attribute(ARTIFACT_TYPE_ATTRIBUTE, ANDROID_MOCKABLE_JAR)
      // AGP registers the transform once per `returnDefaultValues` value, so this disambiguates.
      view.attributes.attribute(MOCKABLE_JAR_RETURN_DEFAULT_VALUES, returnDefaultValues)
    }.files
  }

  private fun createDiffRegistryFactory(
    failureDirProperty: Provider<Directory>,
    isVerifyRun: Provider<Boolean>
  ): () -> Map<Pair<String, String>, DiffImage> =
    {
      val failureDir = failureDirProperty.get().asFile
      if (isVerifyRun.get() && failureDir.exists()) {
        failureDir.listFiles()
          ?.filter { it.name.startsWith("delta-") }
          ?.associate { diff ->
            // TODO: read from failure diff metadata file instead of brittle parsing
            val nameSegments = diff.name.split("_", limit = 3)
            val testClassPackage = nameSegments[0].replace("delta-", "")
            val testClass = "$testClassPackage.${nameSegments[1]}"
            val testMethodWithLabel = nameSegments[2].removeSuffix(".png")

            Pair(testClass, testMethodWithLabel) to DiffImage(
              path = diff.path,
              base64EncodedImage =
              @OptIn(ExperimentalEncodingApi::class)
              Base64.encode(diff.readBytes())
            )
          } ?: emptyMap()
      } else {
        emptyMap()
      }
    }

  @DisableCachingByDefault(because = "Lifecycle task that only forwards --tests to the Test tasks")
  public abstract class PaparazziTask : DefaultTask() {
    @Option(option = "tests", description = "Sets test class or method name to be included, '*' is supported.")
    public open fun setTestNameIncludePatterns(testNamePattern: List<String>): PaparazziTask {
      project.tasks.withType(Test::class.java).configureEach {
        it.setTestNameIncludePatterns(testNamePattern)
      }
      return this
    }
  }

  private fun <T : AbstractTestTask> T.setTestReporter(testReporter: TestReporter) {
    AbstractTestTask::class.java
      .getDeclaredMethod("setTestReporter", TestReporter::class.java).apply {
        isAccessible = true
        invoke(this@setTestReporter, testReporter)
      }
  }

  private fun Project.setupLayoutlibRuntimeDependency(): FileCollection {
    val operatingSystem = OperatingSystem.current()
    val nativeLibraryArtifactId = when {
      operatingSystem.isMacOsX -> {
        val osArch = System.getProperty("os.arch").lowercase(Locale.US)
        if (osArch.startsWith("x86")) "mac" else "mac-arm"
      }

      operatingSystem.isWindows -> "win"
      else -> "linux"
    }

    val nativeRuntimeConfiguration = configurations.create("layoutlibRuntime")
    nativeRuntimeConfiguration.dependencies.add(
      dependencies.create("com.android.tools.layoutlib:layoutlib-runtime:$NATIVE_LIB_VERSION:$nativeLibraryArtifactId")
    )
    dependencies.registerTransform(UnzipTransform::class.java) { transform ->
      transform.from.attribute(ARTIFACT_TYPE_ATTRIBUTE, ArtifactTypeDefinition.JAR_TYPE)
      transform.to.attribute(ARTIFACT_TYPE_ATTRIBUTE, ArtifactTypeDefinition.DIRECTORY_TYPE)
    }

    return nativeRuntimeConfiguration
      .artifactViewFor(ArtifactTypeDefinition.DIRECTORY_TYPE)
      .files
  }

  private fun Project.setupLayoutlibResourcesDependency(): FileCollection {
    val layoutlibResourcesConfiguration = configurations.create("layoutlibResources")
    layoutlibResourcesConfiguration.dependencies.add(
      dependencies.create("com.android.tools.layoutlib:layoutlib-resources:$NATIVE_LIB_VERSION")
    )
    dependencies.registerTransform(UnzipTransform::class.java) { transform ->
      transform.from.attribute(ARTIFACT_TYPE_ATTRIBUTE, ArtifactTypeDefinition.JAR_TYPE)
      transform.to.attribute(ARTIFACT_TYPE_ATTRIBUTE, ArtifactTypeDefinition.DIRECTORY_TYPE)
    }

    return layoutlibResourcesConfiguration
      .artifactViewFor(ArtifactTypeDefinition.DIRECTORY_TYPE)
      .files
  }

  private fun Project.addTestDependency() {
    val dependency = if (isInternal()) {
      dependencies.project(mapOf("path" to ":paparazzi"))
    } else {
      dependencies.create("app.cash.paparazzi:paparazzi:$VERSION")
    }

    val nativeReportRuntimeDeps: List<Dependency> =
      if (reportType == ReportType.NATIVE) {
        buildList {
          nativeReportFrameworks.forEach { framework ->
            add(
              if (isInternal()) {
                dependencies.project(mapOf("path" to ":${framework.moduleName}"))
              } else {
                dependencies.create(framework.coordinates)
              }
            )
          }
          // The engines arrive transitively with the wrapper artifacts; the launcher does not,
          // and Gradle needs it to drive tests through JUnit Platform.
          add(dependencies.create(JUNIT_PLATFORM_LAUNCHER))
        }
      } else {
        emptyList()
      }

    val allowedConfigs = mutableSetOf<String>()

    fun TestConfigurations.addDependencies() {
      allowedConfigs += implementation
      this@addTestDependency.configurations.getByName(implementation).dependencies.add(dependency)
      nativeReportRuntimeDeps.forEach {
        this@addTestDependency.configurations.getByName(runtimeOnly).dependencies.add(it)
      }
    }

    when {
      plugins.hasPlugin(ANDROID_KOTLIN_MULTIPLATFORM_LIBRARY_PLUGIN) -> {
        val kmp = extensions.getByType(KotlinMultiplatformExtension::class.java)
        kmp.targets.configureEach { target ->
          target.compilations.configureEach { compilation ->
            if (compilation is KotlinMultiplatformAndroidHostTestCompilation) {
              compilation.defaultSourceSet.testConfigurations.addDependencies()
            }
          }
        }
      }
      plugins.hasPlugin(KOTLIN_MULTIPLATFORM_PLUGIN) -> {
        val kmp = extensions.getByType(KotlinMultiplatformExtension::class.java)
        with(kmp) {
          sourceSets.androidUnitTest.configure {
            it.testConfigurations.addDependencies()
          }
        }
      }
      else -> {
        val android = extensions.getByType(CommonExtension::class.java)
        android.sourceSets.getByName(TEST_SOURCE_SET_NAME).testConfigurations.addDependencies()

        if (isScreenshotSourceSetEnabled()) {
          // AGP registers the `screenshotTest` source set lazily, so resolve its configuration by
          // name rather than reaching through `android.sourceSets` at apply time.
          val screenshotConfigurationName = "${SCREENSHOT_TEST_SOURCE_SET_NAME}Implementation"
          allowedConfigs += screenshotConfigurationName
          configurations.matching { it.name == screenshotConfigurationName }
            .configureEach { it.dependencies.add(dependency) }
        }
      }
    }

    afterEvaluate {
      val kmp = extensions.findByType(KotlinMultiplatformExtension::class.java) ?: return@afterEvaluate
      kmp.sourceSets.forEach { sourceSet ->
        val configName = sourceSet.implementationConfigurationName
        if (configName in allowedConfigs) return@forEach
        val config = configurations.findByName(configName) ?: return@forEach
        val hasPaparazzi = config.dependencies.any {
          it.group == "app.cash.paparazzi" && it.name == "paparazzi"
        }
        check(!hasPaparazzi) {
          "Paparazzi must not be declared in '$configName', as it should only resolve on Android JVM tests."
        }
      }
    }
  }

  @Suppress("UnstableApiUsage")
  private fun <T : Any> Provider<T>.presentWhen(condition: Provider<Boolean>): Provider<T> =
    condition.filter { it }.flatMap { this }

  private fun Project.snapshotDir(component: Component): Provider<Directory> {
    val sources = component.sources.kotlin?.all
      ?: component.sources.java?.all
      ?: error("No Kotlin or Java sources on ${component.name}")
    val projectDirectory = layout.projectDirectory
    return sources.map { dirs ->
      val sourceSetRoot = dirs.firstOrNull()?.asFile?.parentFile
        ?: error("No source dirs registered for ${component.name}")
      projectDirectory.dir(sourceSetRoot.path).dir("snapshots")
    }
  }

  /**
   * Opts in to running Paparazzi tests from an isolated `src/screenshotTest` source set.
   *
   * This is deliberately Paparazzi's own flag rather than AGP's [AGP_SCREENSHOT_TEST_PROPERTY], so
   * that enabling AGP's screenshot-test source set for another tool does not implicitly hand it to
   * Paparazzi. AGP's flag is still required as well, and is checked for explicitly.
   */
  private fun Project.isScreenshotSourceSetEnabled(): Boolean =
    providers.gradleProperty(ENABLE_SCREENSHOT_SOURCE_SET_PROPERTY).orNull?.toBoolean() == true

  private fun Project.isAgpScreenshotTestEnabled(): Boolean =
    providers.gradleProperty(AGP_SCREENSHOT_TEST_PROPERTY).orNull?.toBoolean() == true

  private fun Project.isInternal(): Boolean = providers.gradleProperty("app.cash.paparazzi.internal").orNull == "true"

  private val reportType: ReportType by lazy {
    when (val raw = providerFactory.gradleProperty("app.cash.paparazzi.reportType").getOrElse("legacy")) {
      "legacy" -> ReportType.LEGACY
      "native" -> ReportType.NATIVE
      else -> error(
        "Unknown app.cash.paparazzi.reportType: '$raw'. Expected one of: legacy, native."
      )
    }
  }

  private val nativeReportFrameworks: Set<TestFramework> by lazy {
    providerFactory.gradleProperty("app.cash.paparazzi.nativeReportFrameworks")
      .getOrElse("junit4")
      .split(',')
      .map { TestFramework.named(it.trim()) }
      .toSet()
  }

  private enum class ReportType { LEGACY, NATIVE }

  private enum class TestFramework(
    val propertyValue: String,
    val engineId: String,
    val moduleName: String,
    val coordinates: String
  ) {
    JUNIT4("junit4", "junit-vintage", "paparazzi-junit-vintage", PAPARAZZI_JUNIT_VINTAGE_COORDINATES),
    JUNIT5("junit5", "junit-jupiter", "paparazzi-junit-jupiter", PAPARAZZI_JUNIT_JUPITER_COORDINATES);

    companion object {
      fun named(value: String): TestFramework =
        entries.firstOrNull { it.propertyValue == value }
          ?: error(
            "Unknown app.cash.paparazzi.nativeReportFrameworks value: '$value'. Expected a " +
              "comma-separated subset of: ${entries.joinToString(", ") { it.propertyValue }}."
          )
    }
  }

  private fun Project.overwriteOnMaxPercentDifferenceProvider(): Provider<String> =
    providers.gradleProperty("app.cash.paparazzi.overwriteOnMaxPercentDifference")

  /**
   * Resolves the `targetSdk` Paparazzi writes into the test manifest.
   *
   * Prefers `android.testOptions.targetSdk` if set, otherwise the project's `compileSdk`,
   * otherwise [DEFAULT_COMPILE_SDK_VERSION]. Mirrors AGP 9's planned default behavior
   * (`BooleanOption.DEFAULT_TARGET_SDK_TO_COMPILE_SDK_IF_UNSET` in AGP sources) of
   * defaulting test rendering to `compileSdk` rather than the variant's resolved
   * `targetSdk` — which on AGP 8.x falls through to `minSdk` when
   * `defaultConfig.targetSdk` is unset, exposing the test render to a lower SDK that
   * Compose/layoutlib don't cleanly support today.
   */
  private fun Project.targetSdk(): Provider<String> =
    providerFactory.provider {
      val commonExtension = extensions.findByType(CommonExtension::class.java)
      val resolved = commonExtension?.testOptions?.targetSdk
        ?: commonExtension?.compileSdk
        ?: DEFAULT_COMPILE_SDK_VERSION
      resolved.toString()
    }

  private fun Provider<List<Directory>>?.relativize(directory: Directory): Provider<List<String>> =
    this?.map { dirs -> dirs.map { directory.relativize(it.asFile) } }
      ?: providerFactory.provider { emptyList() }

  private fun isAgpAtLeast(major: Int): Boolean {
    val agpMajor = ANDROID_GRADLE_PLUGIN_VERSION
      .substringBefore('.')
      .toIntOrNull()
    return agpMajor != null && agpMajor >= major
  }
}

/** Passes absolute-path system properties as `-D` JVM args without adding them to the cache key (#1874). */
internal class PaparazziSystemPropertiesArgumentProvider(
  @get:Internal val systemProperties: Provider<Map<String, String>>
) : CommandLineArgumentProvider {
  override fun asArguments(): Iterable<String> =
    systemProperties.get().entries
      .sortedBy { it.key }
      .map { (key, value) -> "-D$key=$value" }
}

/** The record/verify/clean/delete tasks registered for a single host-test component. */
private class HostTestTasks(
  val record: TaskProvider<out Task>,
  val cleanRecord: TaskProvider<out Task>,
  val verify: TaskProvider<out Task>,
  val delete: TaskProvider<out Task>
)

private const val ANDROID_MOCKABLE_JAR = "android-mockable-jar"
private val MOCKABLE_JAR_RETURN_DEFAULT_VALUES: Attribute<Boolean> =
  Attribute.of("returnDefaultValues", Boolean::class.javaObjectType)

private const val DEFAULT_COMPILE_SDK_VERSION = 37
private const val SCREENSHOT_TEST_SOURCE_SET_NAME = "screenshotTest"
private const val ENABLE_SCREENSHOT_SOURCE_SET_PROPERTY = "app.cash.paparazzi.enableScreenshotTestSourceSet"
private const val AGP_SCREENSHOT_TEST_PROPERTY = "android.experimental.enableScreenshotTest"
private const val ANDROID_KOTLIN_MULTIPLATFORM_LIBRARY_PLUGIN = "com.android.kotlin.multiplatform.library"
private const val KOTLIN_MULTIPLATFORM_PLUGIN = "org.jetbrains.kotlin.multiplatform"
private val MIN_NATIVE_REPORT_GRADLE_VERSION = GradleVersion.version("9.4")

private class TestConfigurations(val implementation: String, val runtimeOnly: String)

private val KotlinSourceSet.testConfigurations: TestConfigurations
  get() = TestConfigurations(implementationConfigurationName, runtimeOnlyConfigurationName)

private val AndroidSourceSet.testConfigurations: TestConfigurations
  get() = TestConfigurations(implementationConfigurationName, runtimeOnlyConfigurationName)
