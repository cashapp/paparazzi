package app.cash.paparazzi.gradle

import app.cash.paparazzi.gradle.utils.capitalize
import com.android.build.api.dsl.CommonExtension
import com.android.build.api.variant.AndroidComponentsExtension
import com.android.build.api.variant.UnitTest
import com.android.build.api.variant.Variant
import org.gradle.api.Project
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.TaskProvider

internal const val PREVIEW_ENABLED_PROPERTY = "app.cash.paparazzi.preview.enabled"
private const val PREVIEW_ACCESSIBILITY_TESTS_PROPERTY = "app.cash.paparazzi.preview.accessibilityTests"
private const val PREVIEW_ACCESSIBILITY_TESTS_INCLUDE_PREVIEW_PARAMETERS_PROPERTY =
  "app.cash.paparazzi.preview.accessibilityTests.includePreviewParameters"

private const val KSP_PLUGIN = "com.google.devtools.ksp"
private const val PREVIEW_SERVICE_FILE =
  "META-INF/services/app.cash.paparazzi.preview.runtime.PaparazziPreviewProvider"

internal fun Project.previewsEnabled(): Boolean = booleanProperty(PREVIEW_ENABLED_PROPERTY).get()

private fun Project.booleanProperty(name: String): Provider<Boolean> =
  providers.gradleProperty(name).map { it.trim().toBoolean() }.orElse(false)

/**
 * Adds the `@Paparazzi` annotation, runtime, KSP processor and JUnit helpers, and passes the
 * module namespace to the processor.
 */
internal fun Project.setupPreviews(extension: AndroidComponentsExtension<*, *, *>, isInternal: Boolean) {
  fun previewDependency(module: String): Any =
    if (isInternal) dependencies.project(mapOf("path" to ":$module")) else "app.cash.paparazzi:$module:$VERSION"

  dependencies.add("implementation", previewDependency("paparazzi-annotations"))
  dependencies.add("implementation", previewDependency("paparazzi-preview-runtime"))
  dependencies.add("testImplementation", previewDependency("paparazzi-preview-test-junit"))

  pluginManager.withPlugin(KSP_PLUGIN) {
    dependencies.add("ksp", previewDependency("paparazzi-preview-processor"))
  }
  afterEvaluate {
    check(pluginManager.hasPlugin(KSP_PLUGIN)) {
      "$PREVIEW_ENABLED_PROPERTY requires the $KSP_PLUGIN plugin to be applied to ${project.path}."
    }
  }

  extension.finalizeDsl { android ->
    val namespace = (android as CommonExtension).namespace
      ?: error("android.namespace must be set to use $PREVIEW_ENABLED_PROPERTY.")
    // Called reflectively: the KSP plugin may be loaded by a different class loader than Paparazzi.
    val ksp = extensions.findByName("ksp") ?: return@finalizeDsl
    ksp.javaClass.getMethod("arg", String::class.java, String::class.java)
      .invoke(ksp, "app.cash.paparazzi.preview.namespace", namespace)
  }
}

/** Registers the task that generates `PreviewTests` for [variant] and adds it to [testVariant]'s sources. */
internal fun Project.registerPreviewTests(variant: Variant, testVariant: UnitTest, deleteSnapshots: TaskProvider<*>) {
  val variantSlug = variant.name.capitalize()
  val generateTask = tasks.register(
    "generate${variantSlug}PaparazziPreviewTests",
    GeneratePreviewTestsTask::class.java
  ) { task ->
    task.description = "Generates snapshot tests for the @Paparazzi previews of variant '${variant.name}'"
    task.namespace.set(variant.namespace)
    task.previewServiceFiles.from(
      layout.buildDirectory.file("generated/ksp/${variant.name}/resources/$PREVIEW_SERVICE_FILE")
    )
    task.accessibilityTests.set(booleanProperty(PREVIEW_ACCESSIBILITY_TESTS_PROPERTY))
    task.accessibilityTestsIncludePreviewParameters.set(
      booleanProperty(PREVIEW_ACCESSIBILITY_TESTS_INCLUDE_PREVIEW_PARAMETERS_PROPERTY)
    )
    task.dependsOn("ksp${variantSlug}Kotlin")
  }

  val sources = testVariant.sources.kotlin
    ?: testVariant.sources.java
    ?: error("No Kotlin or Java sources on ${testVariant.name}")
  sources.addGeneratedSourceDirectory(generateTask, GeneratePreviewTestsTask::outputDir)

  // The snapshot directory is derived from the unit test source directories, which now include
  // the generated one, so deleting snapshots has to wait for it.
  deleteSnapshots.configure { it.dependsOn(generateTask) }
}
