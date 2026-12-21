package app.cash.paparazzi.gradle

import app.cash.paparazzi.gradle.ImageSubject.Companion.assertThat
import app.cash.paparazzi.gradle.PrepareResourcesTask.Config
import com.google.common.truth.Correspondence
import com.google.common.truth.Truth.assertThat
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import okio.buffer
import okio.source
import org.gradle.testkit.runner.BuildResult
import org.gradle.testkit.runner.GradleRunner
import org.gradle.testkit.runner.TaskOutcome
import org.gradle.testkit.runner.TaskOutcome.FROM_CACHE
import org.gradle.testkit.runner.TaskOutcome.SUCCESS
import org.junit.After
import org.junit.Before
import org.junit.Ignore
import org.junit.Test
import java.io.File

@Suppress("ktlint:standard:max-line-length")
class PaparazziPluginTest {
  private val filesToDelete = mutableListOf<File>()

  private lateinit var gradleRunner: GradleRunner

  @Before
  fun setUp() {
    gradleRunner = GradleRunner.create()
      .withPluginClasspath()
  }

  @After
  fun tearDown() {
    filesToDelete.forEach(File::deleteRecursively)
  }

  @Test
  fun androidApplicationPlugin() {
    val fixtureRoot = File("src/test/projects/supports-application-modules")

    val result = gradleRunner
      .withArguments("verifyPaparazziDebug", "--stacktrace")
      .runFixture(fixtureRoot) { build() }

    assertThat(result.task(":preparePaparazziDebugResources")).isNotNull()
    assertThat(result.task(":testDebugUnitTest")).isNotNull()
  }

  @Test
  fun androidDynamicFeaturePlugin() {
    val fixtureRoot = File("src/test/projects/supports-dynamic-feature-modules")

    val result = gradleRunner
      .withArguments(":dynamic_feature:verifyPaparazziDebug", "--stacktrace")
      .runFixture(fixtureRoot) { build() }

    assertThat(result.task(":dynamic_feature:preparePaparazziDebugResources")).isNotNull()
    assertThat(result.task(":dynamic_feature:testDebugUnitTest")).isNotNull()
  }

  @Test
  fun supportsJunitJupiterLibrary() {
    val fixtureRoot = File("src/test/projects/supports-junit-jupiter")

    gradleRunner.withArguments("verifyPaparazziDebug", "--stacktrace")
      .runFixture(fixtureRoot) { build() }
  }

  @Test
  fun missingSupportedPlugins() {
    val fixtureRoot = File("src/test/projects/missing-supported-plugins")

    val result = gradleRunner
      .withArguments("preparePaparazziDebugResources", "--stacktrace")
      .runFixture(fixtureRoot) { buildAndFail() }

    assertThat(result.task(":preparePaparazziDebugResources")).isNull()
    assertThat(result.output).contains(
      "One of com.android.application, com.android.library, com.android.dynamic-feature, com.android.kotlin.multiplatform.library must be applied for Paparazzi to work properly."
    )
  }

  @Test
  fun declareAndroidPluginAfter() {
    val fixtureRoot = File("src/test/projects/declare-android-plugin-after")

    val result = gradleRunner
      .withArguments("preparePaparazziDebugResources", "--stacktrace")
      .runFixture(fixtureRoot) { build() }

    assertThat(result.task(":preparePaparazziDebugResources")).isNotNull()
  }

  @Test
  fun kotlinMultiplatformPluginWithNewAndroidLibraryPlugin() {
    val fixtureRoot = File("src/test/projects/multiplatform-android-plugin")

    val result = gradleRunner
      .withArguments("verifyPaparazziAndroidMain", "--stacktrace")
      .runFixture(fixtureRoot) { build() }

    assertThat(result.task(":preparePaparazziAndroidMainResources")).isNotNull()
  }

  @Test
  fun erroneouslyConfiguredInCommonTest() {
    val fixtureRoot = File("src/test/projects/multiplatform-paparazzi-in-commontest")

    val result = gradleRunner
      .withArguments("preparePaparazziDebugResources", "--stacktrace")
      .runFixture(fixtureRoot) { buildAndFail() }

    assertThat(result.output).contains(
      "Paparazzi must not be declared in 'commonTestImplementation', as it should only resolve on Android JVM tests."
    )
  }

  @Test
  fun excludeAndroidTestSourceSets() {
    val fixtureRoot = File("src/test/projects/exclude-androidtest")

    val result = gradleRunner
      .withArguments("preparePaparazziDebugResources", "--stacktrace")
      .runFixture(fixtureRoot) { build() }

    assertThat(result.task(":preparePaparazziDebugResources")).isNotNull()
  }

  @Test
  fun prepareResourcesCaching() {
    val fixtureRoot = File("src/test/projects/prepare-resources-task-caching")
    val buildDir = fixtureRoot.resolve("build").registerForDeletionOnExit()
    fixtureRoot.resolve("build-cache").registerForDeletionOnExit()

    val firstRun = gradleRunner
      .withArguments("testRelease", "testDebug", "--build-cache", "--stacktrace")
      .runFixture(fixtureRoot) { build() }

    with(firstRun.task(":preparePaparazziDebugResources")) {
      assertThat(this).isNotNull()
      assertThat(this!!.outcome).isNotEqualTo(FROM_CACHE)
    }

    with(firstRun.task(":preparePaparazziReleaseResources")) {
      assertThat(this).isNotNull()
      assertThat(this!!.outcome).isNotEqualTo(FROM_CACHE)
    }

    var resourcesFile = File(fixtureRoot, "build/intermediates/paparazzi/debug/resources.json")
    assertThat(resourcesFile.exists()).isTrue()
    var resourceFileContents = resourcesFile.readLines()
    assertThat(resourceFileContents.any { it.contains("release") }).isFalse()

    resourcesFile = File(fixtureRoot, "build/intermediates/paparazzi/release/resources.json")
    assertThat(resourcesFile.exists()).isTrue()
    resourceFileContents = resourcesFile.readLines()
    assertThat(resourceFileContents.any { it.contains("debug") }).isFalse()

    // delete now (regardless of future cleanup)
    buildDir.deleteRecursively()

    val secondRun = gradleRunner
      .withArguments("testDebug", "--build-cache", "--stacktrace")
      .runFixture(fixtureRoot) { build() }

    with(secondRun.task(":preparePaparazziDebugResources")) {
      assertThat(this).isNotNull()
      assertThat(this!!.outcome).isEqualTo(FROM_CACHE)
    }

    resourcesFile = File(fixtureRoot, "build/intermediates/paparazzi/debug/resources.json")
    assertThat(resourcesFile.exists()).isTrue()
    resourceFileContents = resourcesFile.readLines()
    assertThat(resourceFileContents.any { it.contains("release") }).isFalse()
  }

  @Test
  fun customBuildDir() {
    val fixtureRoot = File("src/test/projects/custom-build-dir")
    fixtureRoot.resolve("custom").registerForDeletionOnExit()

    val result = gradleRunner
      .withArguments("testDebug", "--stacktrace")
      .forwardOutput()
      .runFixture(fixtureRoot) { build() }

    assertThat(result.task(":preparePaparazziDebugResources")).isNotNull()

    val resourcesFile = File(fixtureRoot, "custom/intermediates/paparazzi/debug/resources.json")
    assertThat(resourcesFile.exists()).isTrue()

    val snapshotsDir = File(fixtureRoot, "custom/reports/paparazzi/debug/images")
    assertThat(snapshotsDir.exists()).isTrue()
  }

  @Test
  fun customReportDir() {
    val fixtureRoot = File("src/test/projects/custom-report-dir")
    fixtureRoot.resolve("custom").registerForDeletionOnExit()

    val result = gradleRunner
      .withArguments("testDebug", "--stacktrace")
      .forwardOutput()
      .runFixture(fixtureRoot) { build() }

    assertThat(result.task(":preparePaparazziDebugResources")).isNotNull()

    val resourcesFile = File(fixtureRoot, "build/intermediates/paparazzi/debug/resources.json")
    assertThat(resourcesFile.exists()).isTrue()

    val snapshotsDir = File(fixtureRoot, "custom/our-reports/paparazzi/debug/images")
    assertThat(snapshotsDir.exists()).isTrue()
  }

  @Test
  fun resourceMultiModule() {
    val fixtureRoot = File("src/test/projects/resource-multi-module")

    gradleRunner
      .withArguments("verifyPaparazziDebug", "--stacktrace")
      .forwardOutput()
      .runFixture(fixtureRoot) { build() }
  }

  @Test
  fun invalidChars() {
    val fixtureRoot = File("src/test/projects/invalid-chars")

    val result = gradleRunner
      .withArguments("testDebug", "--stacktrace")
      .runFixture(fixtureRoot) { buildAndFail() }

    assertThat(result.output).doesNotContain("InvalidCharsTest > goodValues[ADDITION] FAILED")
    assertThat(result.output).doesNotContain("InvalidCharsTest > goodValues[SUBTRACTION] FAILED")
    assertThat(result.output).doesNotContain("InvalidCharsTest > goodValues[MULTIPLICATION] FAILED")
    assertThat(result.output).doesNotContain("InvalidCharsTest > goodValues[DIVISION] FAILED")
    assertThat(result.output).contains("InvalidCharsTest > badSnapshotName FAILED")
    assertThat(result.output).doesNotContain("InvalidCharsTest > badValues[char=+] FAILED")
    assertThat(result.output).doesNotContain("InvalidCharsTest > badValues[char=-] FAILED")
    assertThat(result.output).contains("InvalidCharsTest > badValues[char=*] FAILED")
    assertThat(result.output).contains("InvalidCharsTest > badValues[char=/] FAILED")
  }

  @Test
  fun buildClassAccess() {
    val fixtureRoot = File("src/test/projects/build-class")

    gradleRunner
      .withArguments("testDebug", "--stacktrace")
      .runFixture(fixtureRoot) { build() }

    val snapshotsDir = File(fixtureRoot, "custom/reports/paparazzi/debug/images")
    assertThat(snapshotsDir.exists()).isFalse()
  }

  @Test
  fun flagDebugLinkedObjectsIsOff() {
    val fixtureRoot = File("src/test/projects/flag-debug-linked-objects-off")

    val result = gradleRunner
      .withArguments("testDebug", "--stacktrace")
      .runFixture(fixtureRoot) { build() }

    assertThat(result.output).doesNotContain("Objects still linked from the DelegateManager:")
  }

  @Test
  fun flagDebugLinkedObjectsIsOn() {
    val fixtureRoot = File("src/test/projects/flag-debug-linked-objects-on")
    // this is only a warning message, so subsequent runs would otherwise be UP-TO-DATE
    fixtureRoot.resolve("build").registerForDeletionOnExit()

    val result = gradleRunner
      .withArguments("testDebug", "--stacktrace")
      .runFixture(fixtureRoot) { build() }

    assertThat(result.output).contains("Objects still linked from the DelegateManager:")
  }

  @Test
  fun maxPercentDifferenceDefaultSet() {
    val fixtureRoot = File("src/test/projects/max-percent-difference-default-set")
    // this is only a warning message, so subsequent runs would otherwise be UP-TO-DATE
    fixtureRoot.resolve("build").registerForDeletionOnExit()

    val result = gradleRunner
      .withArguments("verifyPaparazziDebug", "--stacktrace")
      .runFixture(fixtureRoot) { build() }

    with(result.task(":testDebugUnitTest")) {
      assertThat(this).isNotNull()
      assertThat(this!!.outcome).isEqualTo(SUCCESS)
    }
  }

  @Test
  fun cacheable() {
    val fixtureRoot = File("src/test/projects/cacheable")
    val buildDir = fixtureRoot.resolve("build").registerForDeletionOnExit()
    fixtureRoot.resolve("build-cache").registerForDeletionOnExit()

    val firstRun = gradleRunner
      .withArguments("testDebug", "--build-cache", "--stacktrace")
      .runFixture(fixtureRoot) { build() }

    with(firstRun.task(":preparePaparazziDebugResources")) {
      assertThat(this).isNotNull()
      assertThat(this!!.outcome).isNotEqualTo(FROM_CACHE)
    }

    buildDir.deleteRecursively()

    val secondRun = gradleRunner
      .withArguments("testDebug", "--build-cache", "--stacktrace")
      .runFixture(fixtureRoot) { build() }

    with(secondRun.task(":preparePaparazziDebugResources")) {
      assertThat(this).isNotNull()
      assertThat(this!!.outcome).isEqualTo(FROM_CACHE)
    }
  }

  @Test
  fun cacheableRelocatable() {
    // Absolute paths in the cache key would strand the first checkout's entries.
    val ciCheckout = File("src/test/projects/cacheable")
    ciCheckout.resolve("build").registerForDeletionOnExit()
    // A sibling: the fixture's settings.gradle finds the shared test settings by relative path.
    val localCheckout = ciCheckout.parentFile.resolve("cacheable-relocated").registerForDeletionOnExit()
    localCheckout.deleteRecursively()
    ciCheckout.walkTopDown()
      .onEnter { it.name !in setOf("build", "build-cache", ".gradle") }
      .filter { it.isFile }
      .forEach { it.copyTo(localCheckout.resolve(it.toRelativeString(ciCheckout))) }

    val sharedCache = File("build/tmp/cacheableRelocatable").registerForDeletionOnExit()
    sharedCache.deleteRecursively()
    val arguments = arrayOf(
      "testDebug",
      "--build-cache",
      "-Dpaparazzi.test.buildCacheDir=${sharedCache.absolutePath}",
      "--stacktrace"
    )

    val ciRun = gradleRunner
      .withArguments(*arguments)
      .runFixture(ciCheckout) { build() }

    with(ciRun.task(":preparePaparazziDebugResources")) {
      assertThat(this).isNotNull()
      assertThat(this!!.outcome).isNotEqualTo(FROM_CACHE)
    }
    with(ciRun.task(":testDebugUnitTest")) {
      assertThat(this).isNotNull()
      assertThat(this!!.outcome).isNotEqualTo(FROM_CACHE)
    }

    val localRun = gradleRunner
      .withArguments(*arguments)
      .runFixture(localCheckout) { build() }

    with(localRun.task(":preparePaparazziDebugResources")) {
      assertThat(this).isNotNull()
      assertThat(this!!.outcome).isEqualTo(FROM_CACHE)
    }
    with(localRun.task(":testDebugUnitTest")) {
      assertThat(this).isNotNull()
      assertThat(this!!.outcome).isEqualTo(FROM_CACHE)
    }

    // Restored outputs must not carry ciCheckout's path. The trailing separator matters:
    // 'cacheable' is a prefix of 'cacheable-relocated'.
    val restored = listOf("build/intermediates/paparazzi", "build/reports/paparazzi", "build/paparazzi")
      .flatMap { localCheckout.resolve(it).walkTopDown() }
      .filter { it.isFile }
    // Keeps the check below from going vacuous if these paths move.
    assertThat(restored).isNotEmpty()

    val leaked = restored
      .filter { it.readText().contains("${ciCheckout.absolutePath}${File.separator}") }
      .map { it.toRelativeString(localCheckout) }
    assertThat(leaked).isEmpty()
  }

  @Test
  fun configurationCache() {
    val fixtureRoot = File("src/test/projects/configuration-cache")

    // check to avoid plugin regressions that might affect Gradle's configuration caching
    // https://docs.gradle.org/current/userguide/configuration_cache.html
    gradleRunner
      .withArguments("testDebug", "--configuration-cache", "--stacktrace")
      .runFixture(fixtureRoot) { build() }
  }

  @Test
  fun configurationCacheWorksWithGeneratedSources() {
    val fixtureRoot = File("src/test/projects/configuration-cache-generated-sources")

    // check to avoid plugin regressions that might affect Gradle's configuration caching
    // https://docs.gradle.org/current/userguide/configuration_cache.html
    gradleRunner
      .withArguments("testDebug", "--configuration-cache", "--stacktrace")
      .runFixture(fixtureRoot) { build() }
  }

  @Test
  fun interceptViewEditMode() {
    val fixtureRoot = File("src/test/projects/edit-mode-intercept")

    gradleRunner
      .withArguments("testDebug", "--stacktrace")
      .runFixture(fixtureRoot) { build() }
  }

  @Test
  fun record() {
    val fixtureRoot = File("src/test/projects/record-mode")

    val result = gradleRunner
      .withArguments("recordPaparazziDebug", "--stacktrace")
      .runFixture(fixtureRoot) { build() }

    assertThat(result.task(":testDebugUnitTest")).isNotNull()

    val snapshotsDir = File(fixtureRoot, "src/test/snapshots").registerForDeletionOnExit()

    val snapshot = File(snapshotsDir, "images/app.cash.paparazzi.plugin.test_RecordTest_record.png")
    assertThat(snapshot.exists()).isTrue()

    val snapshotWithLabel = File(snapshotsDir, "images/app.cash.paparazzi.plugin.test_RecordTest_record_label.png")
    assertThat(snapshotWithLabel.exists()).isTrue()
  }

  @Test
  fun accessibilityHierarchyArtifactsWithoutCompose() {
    val fixtureRoot = File("src/test/projects/accessibility-artifacts-without-compose")
    val snapshotsDir = File(fixtureRoot, "src/test/snapshots").registerForDeletionOnExit()
    val artifactFlag = "-Papp.cash.paparazzi.accessibility.hierarchy.artifacts.enabled=true"

    gradleRunner
      .withArguments("recordPaparazziDebug", artifactFlag, "--stacktrace")
      .runFixture(fixtureRoot) { build() }

    val snapshot = File(snapshotsDir, "images/app.cash.paparazzi.plugin.test_AccessibilityArtifactsTest_snapshot.png")
    assertThat(snapshot.exists()).isTrue()

    val result = gradleRunner
      .withArguments("verifyPaparazziDebug", artifactFlag, "--stacktrace")
      .runFixture(fixtureRoot) { build() }

    assertThat(result.task(":testDebugUnitTest")!!.outcome).isEqualTo(SUCCESS)
  }

  @Test
  fun recordAllVariants() {
    val fixtureRoot = File("src/test/projects/record-mode")
    File(fixtureRoot, "src/test/snapshots").registerForDeletionOnExit()

    val result = gradleRunner
      .withArguments("recordPaparazzi", "--stacktrace")
      .runFixture(fixtureRoot) { build() }

    assertThat(result.task(":recordPaparazziDebug")).isNotNull()
    assertThat(result.task(":recordPaparazziRelease")).isNotNull()
  }

  @Test
  fun recordMultiModuleProject() {
    val fixtureRoot = File("src/test/projects/record-mode-multiple-modules")
    val moduleRoot = File(fixtureRoot, "module")

    val result = gradleRunner
      .withArguments("module:recordPaparazziDebug", "--stacktrace")
      .runFixture(fixtureRoot) { build() }

    assertThat(result.task(":module:testDebugUnitTest")).isNotNull()

    val snapshotsDir = File(moduleRoot, "src/test/snapshots").registerForDeletionOnExit()

    val snapshot = File(snapshotsDir, "images/app.cash.paparazzi.plugin.test_RecordTest_record.png")
    assertThat(snapshot.exists()).isTrue()

    val snapshotWithLabel = File(snapshotsDir, "images/app.cash.paparazzi.plugin.test_RecordTest_record_label.png")
    assertThat(snapshotWithLabel.exists()).isTrue()
  }

  @Test
  fun recordModeSingleTestOfMany() {
    val fixtureRoot = File("src/test/projects/record-mode-multiple-tests")
    val moduleRoot = File(fixtureRoot, "module")

    val result = gradleRunner
      .withArguments("module:recordPaparazziDebug", "--tests=*recordSecond", "--stacktrace")
      .runFixture(fixtureRoot) { build() }

    assertThat(result.task(":module:testDebugUnitTest")).isNotNull()

    val snapshotsDir = File(moduleRoot, "src/test/snapshots").registerForDeletionOnExit()

    val firstSnapshot = File(snapshotsDir, "images/app.cash.paparazzi.plugin.test_RecordTest_recordFirst.png")
    assertThat(firstSnapshot.exists()).isFalse()

    val secondSnapshot = File(snapshotsDir, "images/app.cash.paparazzi.plugin.test_RecordTest_recordSecond_label.png")
    assertThat(secondSnapshot.exists()).isTrue()
  }

  @Test
  fun rerunRecordOnResourceChange() {
    val fixtureRoot = File("src/test/projects/rerun-resource-change")

    val snapshotsDir = File(fixtureRoot, "src/test/snapshots").registerForDeletionOnExit()
    val snapshot = File(snapshotsDir, "images/app.cash.paparazzi.plugin.test_RecordTest_record.png")

    val valuesDir = File(fixtureRoot, "src/main/res/values").registerForDeletionOnExit()
    val destResourceFile = File(valuesDir, "colors.xml")
    val firstResourceFile = File(fixtureRoot, "src/test/resources/colors1.xml")
    val secondResourceFile = File(fixtureRoot, "src/test/resources/colors2.xml")

    // Original resource
    firstResourceFile.copyTo(destResourceFile, overwrite = false)

    // Take 1
    val firstRunResult = gradleRunner
      .withArguments("recordPaparazziDebug", "--stacktrace")
      .runFixture(fixtureRoot) { build() }

    with(firstRunResult.task(":testDebugUnitTest")) {
      assertThat(this).isNotNull()
      assertThat(this!!.outcome).isEqualTo(SUCCESS)
    }
    assertThat(snapshot.exists()).isTrue()

    val firstRunBytes = snapshot.readBytes()

    // Update resource
    secondResourceFile.copyTo(destResourceFile, overwrite = true)

    // Take 2
    val secondRunResult = gradleRunner
      .withArguments("recordPaparazziDebug", "--stacktrace")
      .runFixture(fixtureRoot) { build() }

    with(secondRunResult.task(":testDebugUnitTest")) {
      assertThat(this).isNotNull()
      assertThat(this!!.outcome).isEqualTo(SUCCESS) // not UP-TO-DATE
    }
    assertThat(snapshot.exists()).isTrue()

    val secondRunBytes = snapshot.readBytes()

    // should be different colors
    assertThat(firstRunBytes).isNotEqualTo(secondRunBytes)
  }

  @Test
  fun rerunVerifyOnResourceChange() {
    val fixtureRoot = File("src/test/projects/rerun-resource-change")

    val snapshotsDir = File(fixtureRoot, "src/test/snapshots")
    snapshotsDir.deleteRecursively()
    val valuesDir = File(fixtureRoot, "src/main/res/values")
    valuesDir.deleteRecursively()

    val destResourceFile = File(valuesDir, "colors.xml")
    val firstResourceFile = File(fixtureRoot, "src/test/resources/colors1.xml")
    val secondResourceFile = File(fixtureRoot, "src/test/resources/colors2.xml")

    // Original resource
    firstResourceFile.copyTo(destResourceFile, overwrite = false)

    // Setup
    gradleRunner
      .withArguments("recordPaparazziDebug", "--stacktrace")
      .runFixture(fixtureRoot) { build() }

    // Take 1
    val firstRunResult = gradleRunner
      .withArguments("verifyPaparazziDebug", "--stacktrace")
      .runFixture(fixtureRoot) { build() }

    with(firstRunResult.task(":testDebugUnitTest")) {
      assertThat(this).isNotNull()
      assertThat(this!!.outcome).isEqualTo(SUCCESS) // not UP-TO-DATE
    }

    // Update resource
    secondResourceFile.copyTo(destResourceFile, overwrite = true)

    // Take 2
    val secondRunResult = gradleRunner
      .withArguments("verifyPaparazziDebug", "--stacktrace")
      .runFixture(fixtureRoot) { buildAndFail() }

    with(secondRunResult.task(":testDebugUnitTest")) {
      assertThat(this).isNotNull()
      assertThat(this!!.outcome).isEqualTo(TaskOutcome.FAILED) // not UP-TO-DATE
    }
  }

  @Test
  fun rerunOnAssetChange() {
    val fixtureRoot = File("src/test/projects/rerun-asset-change")

    val snapshotsDir = File(fixtureRoot, "src/test/snapshots").registerForDeletionOnExit()
    val snapshot = File(snapshotsDir, "images/app.cash.paparazzi.plugin.test_RecordTest_record.png")

    val assetsDir = File(fixtureRoot, "src/main/assets").registerForDeletionOnExit()
    val destAssetFile = File(assetsDir, "secret.txt")
    val firstAssetFile = File(fixtureRoot, "src/test/resources/secret1.txt")
    val secondAssetFile = File(fixtureRoot, "src/test/resources/secret2.txt")

    // Original asset
    firstAssetFile.copyTo(destAssetFile, overwrite = false)

    // Take 1
    val firstRunResult = gradleRunner
      .withArguments("recordPaparazziDebug", "--stacktrace")
      .runFixture(fixtureRoot) { build() }

    with(firstRunResult.task(":testDebugUnitTest")) {
      assertThat(this).isNotNull()
      assertThat(this!!.outcome).isEqualTo(SUCCESS)
    }
    assertThat(snapshot.exists()).isTrue()

    val firstRunBytes = snapshot.readBytes()

    // Update asset
    secondAssetFile.copyTo(destAssetFile, overwrite = true)

    // Take 2
    val secondRunResult = gradleRunner
      .withArguments("recordPaparazziDebug", "--stacktrace")
      .runFixture(fixtureRoot) { build() }

    with(secondRunResult.task(":testDebugUnitTest")) {
      assertThat(this).isNotNull()
      assertThat(this!!.outcome).isEqualTo(SUCCESS) // not UP-TO-DATE
    }
    assertThat(snapshot.exists()).isTrue()

    val secondRunBytes = snapshot.readBytes()

    // should be different
    assertThat(firstRunBytes).isNotEqualTo(secondRunBytes)
  }

  @Test
  fun rerunOnReportDeletion() {
    val fixtureRoot = File("src/test/projects/rerun-report")
    val reportDir = File(fixtureRoot, "build/reports/paparazzi/debug").registerForDeletionOnExit()
    val reportHtml = File(reportDir, "index.html")
    assertThat(reportHtml.exists()).isFalse()

    File(fixtureRoot, "src/test/snapshots").registerForDeletionOnExit()

    // Take 1
    val firstRunResult = gradleRunner
      .withArguments("recordPaparazziDebug", "--stacktrace")
      .forwardOutput()
      .runFixture(fixtureRoot) { build() }

    with(firstRunResult.task(":testDebugUnitTest")) {
      assertThat(this).isNotNull()
      assertThat(this!!.outcome).isEqualTo(SUCCESS)
    }
    assertThat(reportHtml.exists()).isTrue()

    // Remove report
    reportDir.deleteRecursively()

    // Take 2
    val secondRunResult = gradleRunner
      .withArguments("recordPaparazziDebug", "--stacktrace")
      .runFixture(fixtureRoot) { build() }

    with(secondRunResult.task(":testDebugUnitTest")) {
      assertThat(this).isNotNull()
      assertThat(this!!.outcome).isEqualTo(SUCCESS) // not UP-TO-DATE
    }
    assertThat(reportHtml.exists()).isTrue()
  }

  @Test
  fun rerunOnSnapshotDeletion() {
    val fixtureRoot = File("src/test/projects/rerun-snapshots")

    val snapshotsDir = File(fixtureRoot, "src/test/snapshots").registerForDeletionOnExit()
    val snapshot = File(snapshotsDir, "images/app.cash.paparazzi.plugin.test_RecordTest_record.png")
    assertThat(snapshot.exists()).isFalse()

    // Take 1
    val firstRunResult = gradleRunner
      .withArguments("recordPaparazziDebug", "--stacktrace")
      .forwardOutput()
      .runFixture(fixtureRoot) { build() }

    with(firstRunResult.task(":testDebugUnitTest")) {
      assertThat(this).isNotNull()
      assertThat(this!!.outcome).isEqualTo(SUCCESS)
    }
    assertThat(snapshot.exists()).isTrue()

    // Remove snapshot
    snapshotsDir.deleteRecursively()

    // Take 2
    val secondRunResult = gradleRunner
      .withArguments("recordPaparazziDebug", "--stacktrace")
      .runFixture(fixtureRoot) { build() }

    with(secondRunResult.task(":testDebugUnitTest")) {
      assertThat(this).isNotNull()
      assertThat(this!!.outcome).isEqualTo(SUCCESS) // not UP-TO-DATE
    }
    assertThat(snapshot.exists()).isTrue()
  }

  @Test
  fun rerunTestsOnPropertyChange() {
    val fixtureRoot = File("src/test/projects/rerun-property-change")
    File(fixtureRoot, "src/test/snapshots").registerForDeletionOnExit()

    // Take 1
    val firstRunResult = gradleRunner
      .withArguments("testDebugUnitTest", "--stacktrace")
      .forwardOutput()
      .runFixture(fixtureRoot) { build() }

    with(firstRunResult.task(":testDebugUnitTest")) {
      assertThat(this).isNotNull()
      assertThat(this!!.outcome).isEqualTo(SUCCESS)
    }

    // Take 2
    val secondRunResult = gradleRunner
      .withArguments("recordPaparazziDebug", "--stacktrace")
      .forwardOutput()
      .runFixture(fixtureRoot) { build() }

    with(secondRunResult.task(":testDebugUnitTest")) {
      assertThat(this).isNotNull()
      assertThat(this!!.outcome).isEqualTo(SUCCESS) // not UP-TO-DATE
    }

    // Take 3
    val thirdRunResult = gradleRunner
      .withArguments("verifyPaparazziDebug", "--stacktrace")
      .forwardOutput()
      .runFixture(fixtureRoot) { build() }

    with(thirdRunResult.task(":testDebugUnitTest")) {
      assertThat(this).isNotNull()
      assertThat(this!!.outcome).isEqualTo(SUCCESS) // not UP-TO-DATE
    }
  }

  @Test
  fun verifySuccess() {
    val fixtureRoot = File("src/test/projects/verify-mode-success")

    val result = gradleRunner
      .withArguments("verifyPaparazziDebug", "--stacktrace")
      .runFixture(fixtureRoot) { build() }

    assertThat(result.task(":testDebugUnitTest")).isNotNull()
  }

  @Test
  fun verifyAllVariants() {
    val fixtureRoot = File("src/test/projects/verify-mode-success")

    val result = gradleRunner
      .withArguments("verifyPaparazzi", "--stacktrace")
      .runFixture(fixtureRoot) { build() }

    assertThat(result.task(":verifyPaparazziDebug")).isNotNull()
    assertThat(result.task(":verifyPaparazziRelease")).isNotNull()
  }

  @Test
  fun verifyDeletesFailures() {
    val fixtureRoot = File("src/test/projects/verify-mode-success")
    val failureDir = File(fixtureRoot, "build/paparazzi/failures/debug").registerForDeletionOnExit()
    failureDir.mkdirs()
    val stale = File(failureDir, "stale.txt")
    stale.writeText("stale")

    val result = gradleRunner
      .withArguments("verifyPaparazziDebug", "--stacktrace")
      .runFixture(fixtureRoot) { build() }

    assertThat(result.task(":testDebugUnitTest")?.outcome).isEqualTo(SUCCESS)
    assertThat(stale.exists()).isFalse()
  }

  @Test
  fun recordPreservesFailures() {
    val fixtureRoot = File("src/test/projects/verify-mode-success")
    val failureDir = File(fixtureRoot, "build/paparazzi/failures/debug").registerForDeletionOnExit()
    failureDir.mkdirs()
    val stale = File(failureDir, "stale.txt")
    stale.writeText("stale")

    val result = gradleRunner
      .withArguments("recordPaparazziDebug", "--stacktrace")
      .runFixture(fixtureRoot) { build() }

    assertThat(result.task(":testDebugUnitTest")?.outcome).isEqualTo(SUCCESS)
    assertThat(stale.exists()).isTrue()
  }

  @Test
  fun verifyFailure() {
    val fixtureRoot = File("src/test/projects/verify-mode-failure")

    val result = gradleRunner
      .withArguments("verifyPaparazziDebug", "--stacktrace")
      .runFixture(fixtureRoot) { buildAndFail() }

    assertThat(result.task(":testDebugUnitTest")).isNotNull()

    val failureDir = File(fixtureRoot, "build/paparazzi/failures/debug").registerForDeletionOnExit()
    val delta = File(failureDir, "delta-app.cash.paparazzi.plugin.test_VerifyTest_verify.png")
    assertThat(delta.exists()).isTrue()

    val goldenImage = File(fixtureRoot, "src/test/resources/expected_delta.png")
    assertThat(delta).isSimilarTo(goldenImage).withDefaultThreshold()
  }

  @Test
  fun verifyFailureNativeReportVintage() {
    val fixtureRoot = File("src/test/projects/verify-mode-failure")
    File(fixtureRoot, "build").registerForDeletionOnExit()

    val result = gradleRunner
      .withArguments(
        "verifyPaparazziDebug",
        "-Papp.cash.paparazzi.reportType=native",
        "--stacktrace"
      )
      .runFixture(fixtureRoot) { buildAndFail() }

    assertThat(result.task(":testDebugUnitTest")).isNotNull()

    assertAttachmentPublished(
      fixtureRoot,
      "VerifyTest",
      "delta-app.cash.paparazzi.plugin.test_VerifyTest_verify.png"
    )
  }

  @Test
  fun verifyFailureNativeReportParameterized() {
    val fixtureRoot = File("src/test/projects/verify-mode-failure-parameterized")
    File(fixtureRoot, "build").registerForDeletionOnExit()
    File(fixtureRoot, "src/test/snapshots").registerForDeletionOnExit()

    gradleRunner
      .withArguments("recordPaparazziDebug", "--stacktrace")
      .runFixture(fixtureRoot) { build() }

    gradleRunner
      .withArguments("verifyPaparazziDebug", "-Papp.cash.paparazzi.reportType=native", "--stacktrace")
      .runFixture(fixtureRoot) { buildAndFail() }

    // The file carries Parameterized's `[0]`, which only the descriptor's display name has.
    assertAttachmentPublished(
      fixtureRoot,
      "ParameterizedVerifyTest",
      "delta-app.cash.paparazzi.plugin.test_ParameterizedVerifyTest_verify[0].png"
    )
  }

  @Test
  fun verifyFailureNativeReportJupiter() {
    val fixtureRoot = File("src/test/projects/verify-mode-failure-jupiter")
    File(fixtureRoot, "build").registerForDeletionOnExit()
    File(fixtureRoot, "src/test/snapshots").registerForDeletionOnExit()

    gradleRunner
      .withArguments("recordPaparazziDebug", "--stacktrace")
      .runFixture(fixtureRoot) { build() }

    gradleRunner
      .withArguments(
        "verifyPaparazziDebug",
        "-Papp.cash.paparazzi.reportType=native",
        "-Papp.cash.paparazzi.nativeReportFrameworks=junit5",
        "--stacktrace"
      )
      .runFixture(fixtureRoot) { buildAndFail() }

    // Jupiter needs no name mapping: MethodSource reports the same name the SDK used.
    assertAttachmentPublished(
      fixtureRoot,
      "JupiterVerifyTest",
      "delta-app.cash.paparazzi.plugin.test_JupiterVerifyTest_verify.png"
    )
  }

  @Test
  fun verifyFailureNativeReportMixedFrameworks() {
    val fixtureRoot = File("src/test/projects/verify-mode-failure-mixed-frameworks")
    File(fixtureRoot, "build").registerForDeletionOnExit()
    File(fixtureRoot, "src/test/snapshots").registerForDeletionOnExit()

    gradleRunner
      .withArguments("recordPaparazziDebug", "--stacktrace")
      .runFixture(fixtureRoot) { build() }

    gradleRunner
      .withArguments(
        "verifyPaparazziDebug",
        "-Papp.cash.paparazzi.reportType=native",
        "-Papp.cash.paparazzi.nativeReportFrameworks=junit4,junit5",
        "--stacktrace"
      )
      .runFixture(fixtureRoot) { buildAndFail() }

    // Both wrappers publish into the same launcher session, so neither may claim the other's diff.
    for (className in listOf("MixedRuleTest", "MixedJupiterTest")) {
      assertAttachmentPublished(
        fixtureRoot,
        className,
        "delta-app.cash.paparazzi.plugin.test_${className}_verify.png"
      )
    }
  }

  @Test
  fun verifySimilar() {
    val fixtureRoot = File("src/test/projects/verify-similar")

    val result = gradleRunner
      .withArguments("verifyPaparazziDebug", "--stacktrace")
      .runFixture(fixtureRoot) { buildAndFail() }

    assertThat(result.task(":testDebugUnitTest")).isNotNull()

    val failureDir = File(fixtureRoot, "build/paparazzi/failures/debug").registerForDeletionOnExit()
    val delta = File(failureDir, "delta-app.cash.paparazzi.plugin.test_VerifyTest_verify.png")
    assertThat(delta.exists()).isTrue()

    val goldenImage = File(fixtureRoot, "src/test/resources/expected_delta.png")
    assertThat(delta).isSimilarTo(goldenImage).withDefaultThreshold()
  }

  @Test
  fun verifySize() {
    val fixtureRoot = File("src/test/projects/verify-size")

    val result = gradleRunner
      .withArguments("verifyPaparazziDebug", "--stacktrace")
      .runFixture(fixtureRoot) { buildAndFail() }

    assertThat(result.task(":testDebugUnitTest")).isNotNull()

    val failureDir = File(fixtureRoot, "build/paparazzi/failures/debug").registerForDeletionOnExit()
    val delta = File(failureDir, "delta-app.cash.paparazzi.plugin.test_VerifyTest_verify.png")
    assertThat(delta.exists()).isTrue()

    val goldenImage = File(fixtureRoot, "src/test/resources/expected_delta.png")
    assertThat(delta).isSimilarTo(goldenImage).withDefaultThreshold()
  }

  @Test
  fun verifyMissingGolden() {
    val fixtureRoot = File("src/test/projects/verify-missing-golden")

    val fileName = "app.cash.paparazzi.plugin.test_VerifyTest_verify.png"
    val snapshot = File(fixtureRoot, "src/test/snapshots/images/$fileName")
    assertThat(snapshot.exists()).isFalse()

    val result = gradleRunner
      .withArguments("verifyPaparazziDebug", "--stacktrace", "--info")
      .runFixture(fixtureRoot) { buildAndFail() }

    assertThat(result.task(":testDebugUnitTest")).isNotNull()

    val failureDir = File(fixtureRoot, "build/paparazzi/failures/debug").registerForDeletionOnExit()

    val golden = File(failureDir, fileName)
    assertThat(golden.exists()).isTrue()

    val delta = File(failureDir, "delta-$fileName")
    assertThat(delta.exists()).isTrue()

    val expectedDelta = File(fixtureRoot, "src/test/resources/expected_delta.png")
    assertThat(delta).isSimilarTo(expectedDelta).withDefaultThreshold()
  }

  @Test
  fun verifySuccessMultiModule() {
    val fixtureRoot = File("src/test/projects/verify-mode-success-multiple-modules")

    val result = gradleRunner
      .withArguments("module:verifyPaparazziDebug", "--stacktrace")
      .runFixture(fixtureRoot) { build() }

    assertThat(result.task(":module:testDebugUnitTest")).isNotNull()
  }

  @Test
  fun verifyFailureMultiModule() {
    val fixtureRoot = File("src/test/projects/verify-mode-failure-multiple-modules")
    val moduleRoot = File(fixtureRoot, "module")

    val result = gradleRunner
      .withArguments("module:verifyPaparazziDebug", "--stacktrace")
      .runFixture(fixtureRoot) { buildAndFail() }

    assertThat(result.task(":module:testDebugUnitTest")).isNotNull()

    val failureDir = File(moduleRoot, "build/paparazzi/failures/debug").registerForDeletionOnExit()
    val delta = File(failureDir, "delta-app.cash.paparazzi.plugin.test_VerifyTest_verify.png")
    assertThat(delta.exists()).isTrue()

    val goldenImage = File(moduleRoot, "src/test/resources/expected_delta.png")
    assertThat(delta).isSimilarTo(goldenImage).withDefaultThreshold()
  }

  @Test
  fun verifyRenderingModes() {
    val fixtureRoot = File("src/test/projects/verify-rendering-modes")

    gradleRunner
      .withArguments("verifyPaparazziDebug", "--stacktrace")
      .runFixture(fixtureRoot) { build() }
  }

  @Test
  fun deleteSnapshots() {
    val fixtureRoot = File("src/test/projects/delete-snapshots")
    val snapshotsDir = File(fixtureRoot, "src/test/snapshots").registerForDeletionOnExit()

    val snapshotName1 = "app.cash.paparazzi.plugin.test_DeleteTest_delete.png"
    val snapshotName2 = "app.cash.paparazzi.plugin.test_DeleteTest_delete_label.png"
    val firstGoldenFile = File(fixtureRoot, "src/test/resources/$snapshotName1")
    val secondGoldenFile = File(fixtureRoot, "src/test/resources/$snapshotName2")

    val snapshot = File(snapshotsDir, "images/$snapshotName1")
    val snapshotWithLabel = File(snapshotsDir, "images/$snapshotName2")

    firstGoldenFile.copyTo(snapshot, overwrite = false)
    secondGoldenFile.copyTo(snapshotWithLabel, overwrite = false)

    assertThat(snapshot.exists()).isTrue()
    assertThat(snapshotWithLabel.exists()).isTrue()

    gradleRunner
      .withArguments("deletePaparazziSnapshots", "--stacktrace")
      .runFixture(fixtureRoot) { build() }

    assertThat(snapshot.exists()).isFalse()
    assertThat(snapshotWithLabel.exists()).isFalse()
  }

  @Test
  fun cleanRecord() {
    val fixtureRoot = File("src/test/projects/clean-record")
    val snapshotsDir = File(fixtureRoot, "src/test/snapshots").registerForDeletionOnExit()

    val snapshotName1 = "app.cash.paparazzi.plugin.test_CleanRecordTest_clean.png"
    val snapshotName2 = "app.cash.paparazzi.plugin.test_CleanRecordTest_clean_keep.png"
    val firstGoldenFile = File(fixtureRoot, "src/test/resources/$snapshotName1")
    val secondGoldenFile = File(fixtureRoot, "src/test/resources/$snapshotName2")

    val snapshotToBeDeleted = File(snapshotsDir, "images/$snapshotName1")
    val snapshotToBeKept = File(snapshotsDir, "images/$snapshotName2")

    firstGoldenFile.copyTo(snapshotToBeDeleted, overwrite = false)
    secondGoldenFile.copyTo(snapshotToBeKept, overwrite = false)

    assertThat(snapshotToBeDeleted.exists()).isTrue()
    assertThat(snapshotToBeKept.exists()).isTrue()

    val result = gradleRunner
      .withArguments("cleanRecordPaparazziDebug", "--stacktrace")
      .runFixture(fixtureRoot) { build() }

    assertThat(result.task(":deleteDebugPaparazziSnapshots")).isNotNull()
    assertThat(result.task(":recordPaparazziDebug")).isNotNull()

    assertThat(snapshotToBeDeleted.exists()).isFalse()
    assertThat(snapshotToBeKept.exists()).isTrue()
  }

  @Test
  fun cleanRecordParallel() {
    val fixtureRoot = File("src/test/projects/clean-record-parallel")
    val snapshotsDir = File(fixtureRoot, "src/test/snapshots").registerForDeletionOnExit()
    val snapshot = File(snapshotsDir, "images/app.cash.paparazzi.plugin.test_CleanRecordParallelTest_record.png")

    val result = gradleRunner
      .withArguments("cleanRecordPaparazziDebug", "--parallel", "--stacktrace")
      .runFixture(fixtureRoot) { build() }

    assertThat(result.task(":deleteDebugPaparazziSnapshots")).isNotNull()
    assertThat(result.task(":recordPaparazziDebug")).isNotNull()

    assertThat(snapshot.exists()).isTrue()
  }

  @Test
  fun widgets() {
    val fixtureRoot = File("src/test/projects/widgets")

    gradleRunner
      .withArguments("verifyPaparazziDebug", "--stacktrace")
      .runFixture(fixtureRoot) { build() }
  }

  @Test
  fun lifecycleOwnerUsages() {
    val fixtureRoot = File("src/test/projects/lifecycle-usages")

    gradleRunner
      .withArguments("testDebug", "--stacktrace")
      .runFixture(fixtureRoot) { build() }

    val snapshotsDir = File(fixtureRoot, "build/reports/paparazzi/debug/images")
    val snapshots = snapshotsDir.listFilesSorted()
    assertThat(snapshots!!).hasSize(3)
  }

  @Test
  fun verifyResourcesGeneratedForJavaProject() {
    val fixtureRoot = File("src/test/projects/verify-resources-java")

    val result = gradleRunner
      .withArguments(":consumer:testDebug", "--stacktrace")
      .runFixture(fixtureRoot) { build() }

    assertThat(result.task(":consumer:preparePaparazziDebugResources")).isNotNull()

    val resourcesFile = File(fixtureRoot, "consumer/build/intermediates/paparazzi/debug/resources.json")
    assertThat(resourcesFile.exists()).isTrue()

    val config = resourcesFile.loadConfig()
    assertThat(config.mainPackage).isEqualTo("app.cash.paparazzi.plugin.test")
    assertThat(config.resourcePackageNames).containsExactly(
      "app.cash.paparazzi.plugin.test",
      "com.example.mylibrary",
      "app.cash.paparazzi.plugin.test.module1",
      "app.cash.paparazzi.plugin.test.module2"
    )
    assertThat(config.projectResourceDirs).containsExactly(
      "src/main/res",
      "src/debug/res",
      "build/generated/res/extra"
    )
    assertThat(config.moduleResourceDirs).containsExactly(
      "../module1/build/intermediates/packaged_res/debug/packageDebugResources",
      "../module2/build/intermediates/packaged_res/debug/packageDebugResources"
    )
    assertThat(config.aarExplodedDirs)
      .comparingElementsUsing(MATCHES_PATTERN)
      .containsExactly("$GRADLE_CACHE_TRANSFORMS_PATH_REGEX/external/res\$")
  }

  @Test
  fun verifyResourcesGeneratedForKotlinProject() {
    val fixtureRoot = File("src/test/projects/verify-resources-kotlin")

    val result = gradleRunner
      .withArguments(":consumer:testDebug", "--stacktrace")
      .runFixture(fixtureRoot) { build() }

    assertThat(result.task(":consumer:preparePaparazziDebugResources")).isNotNull()

    val resourcesFile = File(fixtureRoot, "consumer/build/intermediates/paparazzi/debug/resources.json")
    assertThat(resourcesFile.exists()).isTrue()

    val config = resourcesFile.loadConfig()
    assertThat(config.mainPackage).isEqualTo("app.cash.paparazzi.plugin.test")
    assertThat(config.resourcePackageNames).containsExactly(
      "app.cash.paparazzi.plugin.test",
      "com.example.mylibrary",
      "app.cash.paparazzi.plugin.test.module1",
      "app.cash.paparazzi.plugin.test.module2"
    )
    assertThat(config.projectResourceDirs).containsExactly(
      "src/main/res",
      "src/debug/res",
      "build/generated/res/extra"
    )
    assertThat(config.moduleResourceDirs).containsExactly(
      "../module1/build/intermediates/packaged_res/debug/packageDebugResources",
      "../module2/build/intermediates/packaged_res/debug/packageDebugResources"
    )
    assertThat(config.aarExplodedDirs)
      .comparingElementsUsing(MATCHES_PATTERN)
      .containsExactly("$GRADLE_CACHE_TRANSFORMS_PATH_REGEX/external/res\$")
  }

  @Test
  fun verifyResourcesUpdatedWhenLocalResourceChanges() {
    val fixtureRoot = File("src/test/projects/verify-update-local-resources-change")
    val buildDir = fixtureRoot.resolve("build").registerForDeletionOnExit()
    fixtureRoot.resolve("build-cache").registerForDeletionOnExit()

    val valuesDir = File(fixtureRoot, "src/main/res/values").registerForDeletionOnExit()
    val destResourceFile = File(valuesDir, "colors.xml")
    val firstResourceFile = File(fixtureRoot, "src/test/resources/colors1.xml")
    val secondResourceFile = File(fixtureRoot, "src/test/resources/colors2.xml")

    // Original resource
    firstResourceFile.copyTo(destResourceFile, overwrite = false)

    val firstRun = gradleRunner
      .withArguments("testDebug", "--build-cache", "--stacktrace")
      .forwardOutput()
      .runFixture(fixtureRoot) { build() }

    with(firstRun.task(":preparePaparazziDebugResources")) {
      assertThat(this).isNotNull()
      assertThat(this!!.outcome).isEqualTo(SUCCESS)
    }
    with(firstRun.task(":testDebugUnitTest")) {
      assertThat(this).isNotNull()
      assertThat(this!!.outcome).isEqualTo(SUCCESS)
    }

    val resourcesFile = File(fixtureRoot, "build/intermediates/paparazzi/debug/resources.json")

    var config = resourcesFile.loadConfig()
    assertThat(config.projectResourceDirs).containsExactly(
      "src/main/res",
      "src/debug/res"
    )

    buildDir.deleteRecursively()

    // Update resource
    secondResourceFile.copyTo(destResourceFile, overwrite = true)

    val secondRun = gradleRunner
      .withArguments(":testDebug", "--build-cache", "--stacktrace")
      .forwardOutput()
      .runFixture(fixtureRoot) { build() }

    with(secondRun.task(":preparePaparazziDebugResources")) {
      assertThat(this).isNotNull()
      assertThat(this!!.outcome).isEqualTo(FROM_CACHE) // paths didn't change
    }
    with(secondRun.task(":testDebugUnitTest")) {
      assertThat(this).isNotNull()
      assertThat(this!!.outcome).isEqualTo(SUCCESS) // but contents did
    }

    config = resourcesFile.loadConfig()
    assertThat(config.projectResourceDirs).containsExactly(
      "src/main/res",
      "src/debug/res"
    )
  }

  @Test
  fun verifyResourcesUpdatedWhenModuleResourceChanges() {
    val fixtureRoot = File("src/test/projects/verify-update-module-resources-change")
    fixtureRoot.resolve("build-cache").registerForDeletionOnExit()

    val consumerModuleRoot = File(fixtureRoot, "consumer")
    val buildDir = consumerModuleRoot.resolve("build").registerForDeletionOnExit()

    val producerModuleRoot = File(fixtureRoot, "producer")
    val valuesDir = File(producerModuleRoot, "src/main/res/values").registerForDeletionOnExit()
    val destResourceFile = File(valuesDir, "colors.xml")
    val firstResourceFile = File(producerModuleRoot, "src/test/resources/colors1.xml")
    val secondResourceFile = File(producerModuleRoot, "src/test/resources/colors2.xml")

    // Original resource
    firstResourceFile.copyTo(destResourceFile, overwrite = false)

    val firstRun = gradleRunner
      .withArguments(":consumer:testDebug", "--build-cache", "--stacktrace")
      .forwardOutput()
      .runFixture(fixtureRoot) { build() }

    with(firstRun.task(":consumer:preparePaparazziDebugResources")) {
      assertThat(this).isNotNull()
      assertThat(this!!.outcome).isEqualTo(SUCCESS)
    }
    with(firstRun.task(":consumer:testDebugUnitTest")) {
      assertThat(this).isNotNull()
      assertThat(this!!.outcome).isEqualTo(SUCCESS)
    }

    val resourcesFile = File(consumerModuleRoot, "build/intermediates/paparazzi/debug/resources.json")

    var config = resourcesFile.loadConfig()
    assertThat(config.moduleResourceDirs)
      .containsExactly("../producer/build/intermediates/packaged_res/debug/packageDebugResources")

    buildDir.deleteRecursively()

    // Update resource
    secondResourceFile.copyTo(destResourceFile, overwrite = true)

    val secondRun = gradleRunner
      .withArguments(":consumer:testDebug", "--build-cache", "--stacktrace")
      .forwardOutput()
      .runFixture(fixtureRoot) { build() }

    with(secondRun.task(":consumer:preparePaparazziDebugResources")) {
      assertThat(this).isNotNull()
      assertThat(this!!.outcome).isEqualTo(FROM_CACHE) // paths didn't change
    }
    with(secondRun.task(":consumer:testDebugUnitTest")) {
      assertThat(this).isNotNull()
      assertThat(this!!.outcome).isEqualTo(SUCCESS) // but contents did
    }

    config = resourcesFile.loadConfig()
    assertThat(config.moduleResourceDirs)
      .containsExactly("../producer/build/intermediates/packaged_res/debug/packageDebugResources")
  }

  @Test
  fun verifyResourcesUpdatedWhenExternalDependencyChanges() {
    val fixtureRoot = File("src/test/projects/verify-update-aar-resources-change")
    val buildDir = fixtureRoot.resolve("build").registerForDeletionOnExit()
    fixtureRoot.resolve("build-cache").registerForDeletionOnExit()

    System.setProperty("isFirstRun", "true")

    val firstRun = gradleRunner
      .withArguments(":preparePaparazziDebugResources", "--build-cache", "--stacktrace")
      .forwardOutput()
      .runFixture(fixtureRoot) { build() }

    with(firstRun.task(":preparePaparazziDebugResources")) {
      assertThat(this).isNotNull()
      assertThat(this!!.outcome).isEqualTo(SUCCESS)
    }

    val resourcesFile = File(fixtureRoot, "build/intermediates/paparazzi/debug/resources.json")

    var config = resourcesFile.loadConfig()
    assertThat(config.aarExplodedDirs)
      .comparingElementsUsing(MATCHES_PATTERN)
      .containsExactly(
        "$GRADLE_CACHE_TRANSFORMS_PATH_REGEX/external1/res\$",
        "$GRADLE_CACHE_TRANSFORMS_PATH_REGEX/core-1.20.0/res\$",
        "$GRADLE_CACHE_TRANSFORMS_PATH_REGEX/annotation-experimental-1.4.1/res\$",
        "$GRADLE_CACHE_TRANSFORMS_PATH_REGEX/core-viewtree-1.0.0/res\$",
        // lifecycle-runtime is multiplatform as of 2.10.0, and its Android artifact
        // publishes as lifecycle-runtime.aar, so the transformed directory has no version.
        "$GRADLE_CACHE_TRANSFORMS_PATH_REGEX/lifecycle-runtime/res\$",
        "$GRADLE_CACHE_TRANSFORMS_PATH_REGEX/profileinstaller-1.4.0/res\$",
        "$GRADLE_CACHE_TRANSFORMS_PATH_REGEX/startup-runtime-1.1.1/res\$",
        "$GRADLE_CACHE_TRANSFORMS_PATH_REGEX/tracing-1.2.0/res\$",
        "$GRADLE_CACHE_TRANSFORMS_PATH_REGEX/core-runtime-2.2.0/res\$"
      )

    buildDir.deleteRecursively()

    System.setProperty("isFirstRun", "false")

    val secondRun = gradleRunner
      .withArguments(":preparePaparazziDebugResources", "--build-cache", "--stacktrace")
      .forwardOutput()
      .runFixture(fixtureRoot) { build() }

    with(secondRun.task(":preparePaparazziDebugResources")) {
      assertThat(this).isNotNull()
      assertThat(this!!.outcome).isEqualTo(SUCCESS)
    }

    config = resourcesFile.loadConfig()
    assertThat(config.aarExplodedDirs)
      .comparingElementsUsing(MATCHES_PATTERN)
      .containsExactly(
        "$GRADLE_CACHE_TRANSFORMS_PATH_REGEX/external2/res\$",
        "$GRADLE_CACHE_TRANSFORMS_PATH_REGEX/core-1.20.0/res\$",
        "$GRADLE_CACHE_TRANSFORMS_PATH_REGEX/annotation-experimental-1.4.1/res\$",
        "$GRADLE_CACHE_TRANSFORMS_PATH_REGEX/core-viewtree-1.0.0/res\$",
        "$GRADLE_CACHE_TRANSFORMS_PATH_REGEX/lifecycle-runtime/res\$",
        "$GRADLE_CACHE_TRANSFORMS_PATH_REGEX/profileinstaller-1.4.0/res\$",
        "$GRADLE_CACHE_TRANSFORMS_PATH_REGEX/startup-runtime-1.1.1/res\$",
        "$GRADLE_CACHE_TRANSFORMS_PATH_REGEX/tracing-1.2.0/res\$",
        "$GRADLE_CACHE_TRANSFORMS_PATH_REGEX/core-runtime-2.2.0/res\$"
      )
  }

  @Test
  fun verifyAssetsUpdatedWhenLocalAssetChanges() {
    val fixtureRoot = File("src/test/projects/verify-update-local-assets-change")
    val buildDir = fixtureRoot.resolve("build").registerForDeletionOnExit()
    fixtureRoot.resolve("build-cache").registerForDeletionOnExit()

    val assetsDir = File(fixtureRoot, "src/main/assets").registerForDeletionOnExit()
    val destAssetFile = File(assetsDir, "secret.txt")
    val firstAssetFile = File(fixtureRoot, "src/test/resources/secret1.txt")
    val secondAssetFile = File(fixtureRoot, "src/test/resources/secret2.txt")

    // Original asset
    firstAssetFile.copyTo(destAssetFile, overwrite = false)

    val firstRun = gradleRunner
      .withArguments("testDebug", "--build-cache", "--stacktrace")
      .forwardOutput()
      .runFixture(fixtureRoot) { build() }

    with(firstRun.task(":preparePaparazziDebugResources")) {
      assertThat(this).isNotNull()
      assertThat(this!!.outcome).isEqualTo(SUCCESS)
    }

    with(firstRun.task(":testDebugUnitTest")) {
      assertThat(this).isNotNull()
      assertThat(this!!.outcome).isEqualTo(SUCCESS)
    }

    val resourcesFile = File(fixtureRoot, "build/intermediates/paparazzi/debug/resources.json")

    var config = resourcesFile.loadConfig()
    assertThat(config.projectAssetDirs).containsExactly("src/main/assets", "src/debug/assets")

    buildDir.deleteRecursively()

    // Update asset
    secondAssetFile.copyTo(destAssetFile, overwrite = true)

    val secondRun = gradleRunner
      .withArguments(":testDebug", "--build-cache", "--stacktrace")
      .forwardOutput()
      .runFixture(fixtureRoot) { build() }

    with(secondRun.task(":preparePaparazziDebugResources")) {
      assertThat(this).isNotNull()
      assertThat(this!!.outcome).isEqualTo(FROM_CACHE) // paths didn't change
    }

    with(secondRun.task(":testDebugUnitTest")) {
      assertThat(this).isNotNull()
      assertThat(this!!.outcome).isEqualTo(SUCCESS) // but contents did
    }

    config = resourcesFile.loadConfig()
    assertThat(config.projectAssetDirs).containsExactly("src/main/assets", "src/debug/assets")
  }

  @Test
  fun verifyAssetsUpdatedWhenModuleAssetChanges() {
    val fixtureRoot = File("src/test/projects/verify-update-module-assets-change")
    fixtureRoot.resolve("build-cache").registerForDeletionOnExit()

    val consumerModuleRoot = File(fixtureRoot, "consumer")
    val buildDir = consumerModuleRoot.resolve("build").registerForDeletionOnExit()

    val producerModuleRoot = File(fixtureRoot, "producer")
    val assetsDir = File(producerModuleRoot, "src/main/assets").registerForDeletionOnExit()
    val destAssetFile = File(assetsDir, "secret.txt")
    val firstAssetFile = File(producerModuleRoot, "src/test/resources/secret1.txt")
    val secondAssetFile = File(producerModuleRoot, "src/test/resources/secret2.txt")

    // Original asset
    firstAssetFile.copyTo(destAssetFile, overwrite = false)

    val firstRun = gradleRunner
      .withArguments(":consumer:testDebug", "--build-cache", "--stacktrace")
      .forwardOutput()
      .runFixture(fixtureRoot) { build() }

    with(firstRun.task(":consumer:preparePaparazziDebugResources")) {
      assertThat(this).isNotNull()
      assertThat(this!!.outcome).isEqualTo(SUCCESS)
    }

    with(firstRun.task(":consumer:testDebugUnitTest")) {
      assertThat(this).isNotNull()
      assertThat(this!!.outcome).isEqualTo(SUCCESS)
    }

    val resourcesFile = File(consumerModuleRoot, "build/intermediates/paparazzi/debug/resources.json")

    var config = resourcesFile.loadConfig()
    assertThat(config.projectAssetDirs).containsExactly(
      "src/main/assets",
      "src/debug/assets",
      "../producer/build/intermediates/assets/debug/mergeDebugAssets"
    )

    buildDir.deleteRecursively()

    // Update asset
    secondAssetFile.copyTo(destAssetFile, overwrite = true)

    val secondRun = gradleRunner
      .withArguments(":consumer:testDebug", "--build-cache", "--stacktrace")
      .forwardOutput()
      .runFixture(fixtureRoot) { build() }

    with(secondRun.task(":consumer:preparePaparazziDebugResources")) {
      assertThat(this).isNotNull()
      assertThat(this!!.outcome).isEqualTo(FROM_CACHE) // paths didn't change
    }

    with(secondRun.task(":consumer:testDebugUnitTest")) {
      assertThat(this).isNotNull()
      assertThat(this!!.outcome).isEqualTo(SUCCESS) // but contents did
    }

    config = resourcesFile.loadConfig()
    assertThat(config.projectAssetDirs).containsExactly(
      "src/main/assets",
      "src/debug/assets",
      "../producer/build/intermediates/assets/debug/mergeDebugAssets"
    )
  }

  @Test
  fun verifyAssetsUpdatedWhenExternalDependencyChanges() {
    val fixtureRoot = File("src/test/projects/verify-update-aar-assets-change")
    val buildDir = fixtureRoot.resolve("build").registerForDeletionOnExit()
    fixtureRoot.resolve("build-cache").registerForDeletionOnExit()

    System.setProperty("isFirstRun", "true")

    val firstRun = gradleRunner
      .withArguments(":preparePaparazziDebugResources", "--build-cache", "--stacktrace")
      .forwardOutput()
      .runFixture(fixtureRoot) { build() }

    with(firstRun.task(":preparePaparazziDebugResources")) {
      assertThat(this).isNotNull()
      assertThat(this!!.outcome).isEqualTo(SUCCESS)
    }

    val resourcesFile = File(fixtureRoot, "build/intermediates/paparazzi/debug/resources.json")

    var config = resourcesFile.loadConfig()
    assertThat(config.aarAssetDirs)
      .comparingElementsUsing(MATCHES_PATTERN)
      .containsExactly("$GRADLE_CACHE_TRANSFORMS_PATH_REGEX/external1/assets\$")

    buildDir.deleteRecursively()

    System.setProperty("isFirstRun", "false")

    val secondRun = gradleRunner
      .withArguments(":preparePaparazziDebugResources", "--build-cache", "--stacktrace")
      .forwardOutput()
      .runFixture(fixtureRoot) { build() }

    with(secondRun.task(":preparePaparazziDebugResources")) {
      assertThat(this).isNotNull()
      assertThat(this!!.outcome).isEqualTo(SUCCESS)
    }

    config = resourcesFile.loadConfig()
    assertThat(config.aarAssetDirs)
      .comparingElementsUsing(MATCHES_PATTERN)
      .containsExactly("$GRADLE_CACHE_TRANSFORMS_PATH_REGEX/external2/assets\$")
  }

  @Test
  fun verifyOpenAssets() {
    val fixtureRoot = File("src/test/projects/open-assets")

    gradleRunner
      .withArguments("consumer:testDebug", "--stacktrace")
      .runFixture(fixtureRoot) { build() }
  }

  @Test
  fun verifySnapshot() {
    val fixtureRoot = File("src/test/projects/verify-snapshot")

    val result = gradleRunner
      .withArguments("verifyPaparazziDebug", "--stacktrace")
      .runFixture(fixtureRoot) { build() }

    assertThat(result.task(":preparePaparazziDebugResources")).isNotNull()
    assertThat(result.task(":testDebugUnitTest")).isNotNull()
  }

  @Test
  fun verifyGif() {
    val fixtureRoot = File("src/test/projects/verify-gif")

    val result = gradleRunner
      .withArguments("verifyPaparazziDebug", "--stacktrace")
      .runFixture(fixtureRoot) { build() }

    assertThat(result.task(":preparePaparazziDebugResources")).isNotNull()
    assertThat(result.task(":testDebugUnitTest")).isNotNull()
  }

  @Test
  fun verifyVectorDrawables() {
    val fixtureRoot = File("src/test/projects/verify-svgs")

    gradleRunner
      .withArguments("verifyPaparazziDebug", "--stacktrace")
      .runFixture(fixtureRoot) { build() }
  }

  @Test
  fun verifyRecyclerView() {
    val fixtureRoot = File("src/test/projects/verify-recyclerview")

    gradleRunner
      .withArguments("verifyPaparazziDebug", "--stacktrace")
      .runFixture(fixtureRoot) { build() }
  }

  @Test
  fun withoutAppCompat() {
    val fixtureRoot = File("src/test/projects/appcompat-missing")

    gradleRunner
      .withArguments("verifyPaparazziDebug", "--stacktrace")
      .runFixture(fixtureRoot) { build() }
  }

  @Test
  fun withAppCompat() {
    val fixtureRoot = File("src/test/projects/appcompat-present")

    gradleRunner
      .withArguments("verifyPaparazziDebug", "--stacktrace")
      .runFixture(fixtureRoot) { build() }
  }

  @Test
  @Ignore
  fun withMaterialComponents() {
    val fixtureRoot = File("src/test/projects/material-components-present")

    gradleRunner
      .withArguments("verifyPaparazziDebug", "--stacktrace")
      .runFixture(fixtureRoot) { build() }
  }

  @Test
  fun customFonts() {
    val fixtureRoot = File("src/test/projects/custom-fonts")

    gradleRunner
      .withArguments("verifyPaparazziDebug", "--stacktrace")
      .runFixture(fixtureRoot) { build() }
  }

  @Test
  fun textAppearances() {
    val fixtureRoot = File("src/test/projects/text-appearances")

    gradleRunner
      .withArguments("verifyPaparazziDebug", "--stacktrace")
      .runFixture(fixtureRoot) { build() }
  }

  @Test
  fun verifyAaptAttrResourceParsing() {
    val fixtureRoot = File("src/test/projects/verify-aapt")

    gradleRunner
      .withArguments("verifyPaparazziDebug", "--stacktrace")
      .runFixture(fixtureRoot) { build() }
  }

  @Test
  fun ninePatch() {
    val fixtureRoot = File("src/test/projects/nine-patch")

    gradleRunner
      .withArguments("verifyPaparazziDebug", "--stacktrace")
      .runFixture(fixtureRoot) { build() }
  }

  @Test
  fun transitiveResources() {
    val fixtureRoot = File("src/test/projects/transitive-resources")

    gradleRunner
      .withArguments("module:verifyPaparazziDebug", "--stacktrace")
      .runFixture(fixtureRoot) { build() }
  }

  @Test
  fun testClasspathResources() {
    val fixtureRoot = File("src/test/projects/test-classpath-resources")

    gradleRunner
      .withArguments("module:testDebug", "--stacktrace")
      .runFixture(fixtureRoot) { build() }

    val config = File(fixtureRoot, "module/build/intermediates/paparazzi/debug/resources.json").loadConfig()
    assertThat(config.resourcePackageNames).containsNoDuplicates()
    assertThat(config.resourcePackageNames).contains("com.example.mylibrary")
    assertThat(config.resourcePackageNames).doesNotContain("androidx.room.ktx")
  }

  @Test
  fun compose() {
    val fixtureRoot = File("src/test/projects/compose")
    gradleRunner
      .withArguments("verifyPaparazziDebug", "--stacktrace")
      .runFixture(fixtureRoot) { build() }
  }

  @Test
  fun composeLeaks() {
    val fixtureRoot = File("src/test/projects/compose-leaks")

    gradleRunner
      .withArguments("testDebug", "--stacktrace")
      .runFixture(fixtureRoot) { build() }
  }

  @Test
  fun composeRecomposition() {
    val fixtureRoot = File("src/test/projects/compose-recomposition")

    gradleRunner
      .withArguments("verifyPaparazziDebug", "--stacktrace")
      .runFixture(fixtureRoot) { build() }
  }

  @Test
  fun similarImagesProduceUniqueSnapshots() {
    val fixtureRoot = File("src/test/projects/similar-images")

    gradleRunner
      .withArguments("recordPaparazziDebug", "--stacktrace")
      .runFixture(fixtureRoot) { build() }

    val reportsDir = File(fixtureRoot, "build/reports/paparazzi/debug/images")
    assertThat(reportsDir.listFiles()!!).hasLength(3)
  }

  @Test
  fun composeViewTreeLifecycle() {
    val fixtureRoot = File("src/test/projects/compose-lifecycle-owner")
    gradleRunner
      .withArguments("testDebug", "--stacktrace")
      .runFixture(fixtureRoot) { build() }

    val snapshotsDir = File(fixtureRoot, "build/reports/paparazzi/debug/images")
    val snapshots = snapshotsDir.listFiles()
    assertThat(snapshots!!).hasLength(1)
  }

  @Test
  fun composeWear() {
    val fixtureRoot = File("src/test/projects/compose-wear")
    gradleRunner
      .withArguments("verifyPaparazziDebug", "--stacktrace")
      .runFixture(fixtureRoot) { build() }
  }

  @Test
  fun accessibilityRendering() {
    val fixtureRoot = File("src/test/projects/accessibility-rendering")
    gradleRunner
      .withArguments("verifyPaparazziDebug", "--stacktrace")
      .runFixture(fixtureRoot) { build() }
  }

  @Test
  fun accessibilityHierarchyArtifactsOptIn() {
    val fixtureRoot = File("src/test/projects/accessibility-hierarchy-artifact")
    val snapshotsDir = File(fixtureRoot, "src/test/snapshots").registerForDeletionOnExit()
    val accessibilitySnapshot = File(
      snapshotsDir,
      "artifacts/accessibility-hierarchy/app.cash.paparazzi.plugin.test_AccessibilityHierarchyArtifactTest_record_accessibility.json"
    )

    val recordResult = gradleRunner
      .withArguments("recordPaparazziDebug", "--stacktrace")
      .runFixture(fixtureRoot) { build() }
    with(recordResult.task(":testDebugUnitTest")) {
      assertThat(this).isNotNull()
      assertThat(this!!.outcome).isEqualTo(SUCCESS)
    }
    assertThat(accessibilitySnapshot.exists()).isTrue()
    val artifact = Moshi.Builder().build().adapter(Map::class.java).fromJson(accessibilitySnapshot.readText())!!
    assertThat(artifact["schemaVersion"]).isEqualTo(1.0)
    val frame = (artifact["frames"] as List<*>).single() as Map<*, *>
    val labels = (frame["elements"] as List<*>).flatMap { element ->
      val semantics = (element as Map<*, *>)["semantics"] as Map<*, *>
      semantics["labels"] as? List<*> ?: emptyList<Any>()
    }
    assertThat(labels).containsExactly("Dialog overlay", "First", "Second").inOrder()

    val composeSnapshot = File(
      snapshotsDir,
      "artifacts/accessibility-hierarchy/app.cash.paparazzi.plugin.test_AccessibilityHierarchyArtifactTest_composeSemantics.json"
    )
    val compose = Moshi.Builder().build().adapter(Map::class.java).fromJson(composeSnapshot.readText())!!
    val composeFrame = (compose["frames"] as List<*>).single() as Map<*, *>
    val semantics = (composeFrame["elements"] as List<*>).map { (it as Map<*, *>)["semantics"] }
    // Identical legends can represent different roles. Only the visible clickable parent supplies an action.
    assertThat(semantics).containsExactly(
      mapOf("labels" to listOf("Pay"), "role" to "Button"),
      mapOf("labels" to listOf("Pay, Button")),
      mapOf("labels" to listOf("Pay"), "onClick" to emptyMap<String, Any>()),
      mapOf("labels" to listOf("Pay"))
    ).inOrder()

    val verifyResult = gradleRunner
      .withArguments("verifyPaparazziDebug", "--stacktrace")
      .runFixture(fixtureRoot) { build() }
    with(verifyResult.task(":testDebugUnitTest")) {
      assertThat(this).isNotNull()
      assertThat(this!!.outcome).isEqualTo(SUCCESS)
    }

    val unrelatedFile = File(snapshotsDir, "artifacts/other.json").apply { writeText("{}") }
    gradleRunner
      .withArguments("deletePaparazziSnapshots", "--stacktrace")
      .runFixture(fixtureRoot) { build() }
    assertThat(accessibilitySnapshot.exists()).isFalse()
    assertThat(composeSnapshot.exists()).isFalse()
    assertThat(unrelatedFile.exists()).isTrue()
  }

  @Test
  fun accessibilityArtifactFailureNativeReport() {
    val fixtureRoot = File("src/test/projects/accessibility-hierarchy-artifact")
    val snapshotsDir = File(fixtureRoot, "src/test/snapshots").registerForDeletionOnExit()
    File(fixtureRoot, "build").registerForDeletionOnExit()
    val snapshotName = "app.cash.paparazzi.plugin.test_AccessibilityHierarchyArtifactTest_record_accessibility"
    val golden = File(snapshotsDir, "artifacts/accessibility-hierarchy/$snapshotName.json")
    val imageFile = File(snapshotsDir, "images/$snapshotName.png")
    val failureImage = File(fixtureRoot, "build/paparazzi/failures/debug/accessibility-$snapshotName.png")
    val smallSnapshotName = "app.cash.paparazzi.plugin.test_AccessibilityHierarchyArtifactTest_recordSmall_accessibility"
    val smallGolden = File(snapshotsDir, "artifacts/accessibility-hierarchy/$smallSnapshotName.json")
    val smallImageFile = File(snapshotsDir, "images/$smallSnapshotName.png")
    val smallFailureImage = File(fixtureRoot, "build/paparazzi/failures/debug/accessibility-$smallSnapshotName.png")

    gradleRunner
      .withArguments("recordPaparazziDebug", "-Papp.cash.paparazzi.reportType=native", "--stacktrace")
      .runFixture(fixtureRoot) { build() }
    val originalImage = imageFile.readBytes()
    val originalArtifact = golden.readText()
    val originalSmallImage = smallImageFile.readBytes()
    val originalSmallArtifact = smallGolden.readText()
    assertThat(failureImage.exists()).isFalse()
    assertThat(smallFailureImage.exists()).isFalse()

    gradleRunner
      .withArguments("verifyPaparazziDebug", "-Papp.cash.paparazzi.reportType=native", "--stacktrace")
      .runFixture(fixtureRoot) { build() }
    assertThat(failureImage.exists()).isFalse()
    assertThat(smallFailureImage.exists()).isFalse()

    // Change only semantics: the main image still matches, so this attachment must come from
    // artifact verification rather than the pixel diff path. The dialog exercises window bounds.
    golden.writeText(originalArtifact.replace("Dialog overlay", "Expected dialog"))
    smallGolden.writeText(originalSmallArtifact.replace("Icon", "Expected icon"))
    val result = gradleRunner
      .withArguments("verifyPaparazziDebug", "-Papp.cash.paparazzi.reportType=native", "--stacktrace")
      .runFixture(fixtureRoot) { buildAndFail() }
    assertThat(result.task(":testDebugUnitTest")!!.outcome).isEqualTo(TaskOutcome.FAILED)
    val artifactDiff =
      File(fixtureRoot, "build/paparazzi/failures/debug/diff-accessibility-hierarchy-$snapshotName.json.txt")
    assertThat(artifactDiff.readText()).contains("Artifact mismatch for 'accessibility-hierarchy.json'")
    assertAttachmentPublished(fixtureRoot, "AccessibilityHierarchyArtifactTest", failureImage.name)
    val snapshotImage = javax.imageio.ImageIO.read(imageFile)
    val diagnosticImage = javax.imageio.ImageIO.read(failureImage)
    assertThat(snapshotImage.height).isEqualTo(1000)
    assertThat(diagnosticImage.width).isEqualTo(1080 * 2)
    assertThat(diagnosticImage.height).isEqualTo(1920)
    assertThat(imageFile.readBytes()).isEqualTo(originalImage)
    assertThat(File(fixtureRoot, "build/paparazzi/failures/debug/delta-$snapshotName.png").exists()).isFalse()
    assertAttachmentPublished(fixtureRoot, "AccessibilityHierarchyArtifactTest", smallFailureImage.name)
    val smallSnapshotImage = javax.imageio.ImageIO.read(smallImageFile)
    val smallDiagnosticImage = javax.imageio.ImageIO.read(smallFailureImage)
    assertThat(smallSnapshotImage.width).isLessThan(100)
    assertThat(smallDiagnosticImage.width).isGreaterThan(smallSnapshotImage.width * 2)
    assertThat(smallDiagnosticImage.height).isGreaterThan(smallSnapshotImage.height)
    assertThat(smallImageFile.readBytes()).isEqualTo(originalSmallImage)
    assertThat(File(fixtureRoot, "build/paparazzi/failures/debug/delta-$smallSnapshotName.png").exists()).isFalse()

    golden.writeText(originalArtifact)
    smallGolden.writeText(originalSmallArtifact)
    gradleRunner
      .withArguments("verifyPaparazziDebug", "-Papp.cash.paparazzi.reportType=native", "--stacktrace")
      .runFixture(fixtureRoot) { build() }
    assertThat(failureImage.exists()).isFalse()
    assertThat(smallFailureImage.exists()).isFalse()
  }

  @Test
  fun snapshotReport() {
    val fixtureRoot = File("src/test/projects/report-snapshots")
    val testReportDir = File(fixtureRoot, "build/reports/tests/testDebugUnitTest/classes")

    val result = gradleRunner
      .withArguments("verifyPaparazziDebug", "--stacktrace")
      .runFixture(fixtureRoot) { buildAndFail() }

    val testTask = result.task(":testDebugUnitTest")
    assertThat(testTask).isNotNull()
    assertThat(testTask!!.outcome).isEqualTo(TaskOutcome.FAILED)

    val simpleTestHtmlFile = File(testReportDir, "app.cash.paparazzi.plugin.test.SimpleTest.html")
    var htmlText = simpleTestHtmlFile.readText()
    assertThat(htmlText).contains("<img")
    assertThat(htmlText).contains("delta-app.cash.paparazzi.plugin.test_SimpleTest_compose.png")
    assertThat(htmlText).contains("Failed tests")
    assertThat(htmlText).contains("Tests")
    assertThat(htmlText).contains("Standard output")
    assertThat(htmlText).contains("Standard error")

    val testParamInjectorTestHtmlFile =
      File(testReportDir, "app.cash.paparazzi.plugin.test.TestParameterInjectorTest.html")
    htmlText = testParamInjectorTestHtmlFile.readText()
    assertThat(htmlText).contains("<img")
    assertThat(htmlText).contains("delta-app.cash.paparazzi.plugin.test_TestParameterInjectorTest_compose[darkMode=false,fontScale=1.0].png")
    assertThat(htmlText).contains("Failed tests")
    assertThat(htmlText).contains("Tests")
    assertThat(htmlText).contains("Standard output")
    assertThat(htmlText).contains("Standard error")
  }

  @Test
  fun configIsUpdatable() {
    val fixtureRoot = File("src/test/projects/update-paparazzi-config")

    gradleRunner
      .withArguments("verifyPaparazziDebug", "--stacktrace")
      .runFixture(fixtureRoot) { build() }
  }

  @Test
  fun scaledVersusFullDeviceResolution() {
    val fixtureRoot = File("src/test/projects/device-resolution")

    gradleRunner
      .withArguments("verifyPaparazziDebug", "--stacktrace")
      .runFixture(fixtureRoot) { build() }
  }

  @Test
  fun localeQualifier() {
    val fixtureRoot = File("src/test/projects/locale-qualifier")

    gradleRunner
      .withArguments("verifyPaparazziDebug", "--stacktrace")
      .runFixture(fixtureRoot) { build() }
  }

  @Test
  fun layoutDirection() {
    val fixtureRoot = File("src/test/projects/layout-direction")

    gradleRunner
      .withArguments("verifyPaparazziDebug", "--stacktrace")
      .runFixture(fixtureRoot) { build() }
  }

  @Test
  fun nightMode() {
    val fixtureRoot = File("src/test/projects/night-mode")

    gradleRunner
      .withArguments("verifyPaparazziDebug", "--stacktrace")
      .runFixture(fixtureRoot) { build() }
  }

  @Test
  fun disabledUnitTestVariant() {
    val fixtureRoot = File("src/test/projects/disabled-unit-test-variant")
    gradleRunner
      .withArguments("testDebug")
      .runFixture(fixtureRoot) { build() }
  }

  @Test
  fun verifyCoroutineDelay() {
    val fixtureRoot = File("src/test/projects/coroutine-delay-main")

    val result = gradleRunner
      .withArguments("testDebug", "--stacktrace")
      .runFixture(fixtureRoot) { build() }

    assertThat(result.task(":testDebugUnitTest")).isNotNull()
  }

  @Test
  fun accessibilityErrorsLogged() {
    val fixtureRoot = File("src/test/projects/validate-accessibility")
    // this is only a warning message, so subsequent runs would otherwise be UP-TO-DATE
    fixtureRoot.resolve("build").registerForDeletionOnExit()

    val result = gradleRunner
      .withArguments("testDebug", "--stacktrace")
      .runFixture(fixtureRoot) { build() }

    assertThat(result.output).contains(
      "\u001B[33mAccessibility issue of type LOW_CONTRAST on no-id:\u001B[0m " +
        "The item's text contrast ratio is 1.00. This ratio is based on a text color of #FFFFFF " +
        "and background color of #FFFFFF. Consider increasing this item's text contrast ratio to " +
        "4.50 or greater."
    )
  }

  @Test
  fun jacoco() {
    val fixtureRoot = File("src/test/projects/jacoco")

    gradleRunner
      .withArguments("testDebug", "--stacktrace")
      .runFixture(fixtureRoot) { build() }

    val jacocoExecutionData = File(fixtureRoot, "build/jacoco/testDebugUnitTest.exec")
    assertThat(jacocoExecutionData.exists()).isTrue()
  }

  @Test
  fun screenOrientation() {
    val fixtureRoot = File("src/test/projects/verify-orientation")

    gradleRunner
      .withArguments("verifyPaparazziDebug", "--stacktrace")
      .runFixture(fixtureRoot) { build() }
  }

  @Test
  fun screenRound() {
    val fixtureRoot = File("src/test/projects/verify-screen-round")

    gradleRunner
      .withArguments("verifyPaparazziDebug", "--stacktrace")
      .runFixture(fixtureRoot) { build() }
  }

  @Test
  fun robolectric() {
    val fixtureRoot = File("src/test/projects/robolectric")

    gradleRunner
      .withArguments("testDebug", "--stacktrace")
      .runFixture(fixtureRoot) { build() }
  }

  @Test
  fun composeLaunchedEffectExceptionPropagates() {
    val fixtureRoot = File("src/test/projects/compose-launched-effect-exception")

    val result = gradleRunner
      .withArguments("testDebug", "--stacktrace")
      .runFixture(fixtureRoot) { buildAndFail() }

    assertThat(result.task(":testDebugUnitTest")).isNotNull()
    assertThat(result.output).contains("LaunchedEffectExceptionTest > launchedEffectExceptionPropagates FAILED")
    assertThat(result.output).contains("java.lang.IllegalStateException: Exception thrown in LaunchedEffect")
  }

  @Test
  fun overwriteSnapshotOnMaxPercentDiff() {
    val fixtureRoot = File("src/test/projects/overwrite-on-max-percent-difference")

    val dontRecordFile =
      File(fixtureRoot, "src/test/snapshots/images/app.cash.paparazzi.plugin.test_RecordSnapshotTest_dontRecord.png")
    val dontRecordLastModified = dontRecordFile.lastModified()
    val recordFile =
      File(fixtureRoot, "src/test/snapshots/images/app.cash.paparazzi.plugin.test_RecordSnapshotTest_record.png")
    val recordLastModified = recordFile.lastModified()

    gradleRunner
      .withArguments("recordPaparazziDebug", "--stacktrace")
      .runFixture(fixtureRoot) { build() }

    assertThat(dontRecordLastModified).isEqualTo(dontRecordFile.lastModified())
    assertThat(recordLastModified).isNotEqualTo(recordFile.lastModified())
  }

  private fun File.loadConfig() = source().buffer().use { CONFIG_ADAPTER.fromJson(it)!! }

  private fun GradleRunner.runFixture(projectRoot: File, action: GradleRunner.() -> BuildResult): BuildResult {
    val settings = File(projectRoot, "settings.gradle")
    val gradleProperties = File(projectRoot, "gradle.properties")
    var generatedSettings = false
    var generatedGradleProperties = false

    return try {
      if (!settings.exists()) {
        settings.createNewFile()
        settings.writeText("apply from: \"../test.settings.gradle\"")
        generatedSettings = true
      }

      if (!gradleProperties.exists()) {
        gradleProperties.createNewFile()
        gradleProperties.writeText(
          """
            |android.dependencyResolutionAtConfigurationTime.disallow=true
          """.trimMargin()
        )
        generatedGradleProperties = true
      }

      withProjectDir(projectRoot).action()
    } finally {
      if (generatedSettings) settings.delete()
      if (generatedGradleProperties) gradleProperties.delete()
    }
  }

  private fun File.registerForDeletionOnExit() = apply { filesToDelete += this }

  private fun File.listFilesSorted() = listFiles()?.sortedBy { it.lastModified() }

  /**
   * Asserts that [deltaName] was both written by Paparazzi and published as an attachment on
   * [className]'s own report page. Checking per page rather than across the whole report means an
   * attachment landing on another test fails here; the report's own filenames are opaque hashes at
   * a depth that varies by test shape, so its pages have to be discovered rather than addressed.
   */
  private fun assertAttachmentPublished(fixtureRoot: File, className: String, deltaName: String) {
    assertThat(File(fixtureRoot, "build/paparazzi/failures/debug/$deltaName").exists()).isTrue()

    val attachmentImage = Regex("""<img src="[^"]*${Regex.escape(deltaName)}"""")
    val carrying = File(fixtureRoot, "build/reports/tests/testDebugUnitTest")
      .walkTopDown()
      .filter { it.isFile && it.extension == "html" }
      .map { it.readText() }
      .filter { attachmentImage.containsMatchIn(it) }
      .toList()

    assertThat(carrying).hasSize(1)
    assertThat(carrying.single()).contains(className)
  }

  companion object {
    private const val GRADLE_CACHE_TRANSFORMS_PATH_REGEX = "^caches/[0-9]{1,2}.[0-9]{1,2}(.[0-9])?(-rc-[0-9]{1,2})?/transforms/[0-9a-f]{32}/(workspace/)?transformed"

    private val CONFIG_ADAPTER =
      Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()!!.adapter(Config::class.java)
    private val MATCHES_PATTERN = Correspondence.from<String, String>(
      { actual, expected -> actual.matches(expected.toRegex()) }, "matches"
    )
  }
}
