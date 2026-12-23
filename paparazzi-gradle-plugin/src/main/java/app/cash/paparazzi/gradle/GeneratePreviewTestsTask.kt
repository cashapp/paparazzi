package app.cash.paparazzi.gradle

import org.gradle.api.DefaultTask
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import java.io.File

/**
 * Generates a parameterized `PreviewTests` class that snapshots every `@Paparazzi` preview of
 * the module.
 *
 * The previews are found at test runtime through `PaparazziPreviewLocator`, so this task only
 * needs to know whether the processor generated any. When it didn't, the output is emptied so
 * a module that removes its last preview doesn't keep a stale test.
 */
@CacheableTask
public abstract class GeneratePreviewTestsTask : DefaultTask() {
  /** The `META-INF/services` file KSP writes when the module declares previews. */
  @get:InputFiles
  @get:PathSensitive(PathSensitivity.RELATIVE)
  public abstract val previewServiceFiles: ConfigurableFileCollection

  @get:Input
  public abstract val namespace: Property<String>

  /** Also generate `PreviewAccessibilityTests`, rendered with `AccessibilityRenderExtension`. */
  @get:Input
  public abstract val accessibilityTests: Property<Boolean>

  /** Include `@PreviewParameter` previews in `PreviewAccessibilityTests`. */
  @get:Input
  public abstract val accessibilityTestsIncludePreviewParameters: Property<Boolean>

  @get:OutputDirectory
  public abstract val outputDir: DirectoryProperty

  init {
    accessibilityTests.convention(false)
    accessibilityTestsIncludePreviewParameters.convention(false)
  }

  @TaskAction
  public fun generate() {
    val outputRoot = outputDir.get().asFile
    outputRoot.deleteRecursively()
    outputRoot.mkdirs()

    if (previewServiceFiles.files.none { it.isFile && it.length() > 0 }) return

    val namespace = namespace.get()
    val packageDir = File(outputRoot, namespace.replace('.', '/')).apply { mkdirs() }
    File(packageDir, "PreviewTests.kt").writeText(
      previewTestsSource(
        namespace = namespace,
        className = "PreviewTests",
        renderingMode = "SHRINK",
        includePreviewParameters = true,
        accessibility = false
      )
    )
    if (accessibilityTests.get()) {
      File(packageDir, "PreviewAccessibilityTests.kt").writeText(
        previewTestsSource(
          namespace = namespace,
          className = "PreviewAccessibilityTests",
          // AccessibilityRenderExtension doesn't support SHRINK.
          renderingMode = "NORMAL",
          includePreviewParameters = accessibilityTestsIncludePreviewParameters.get(),
          accessibility = true
        )
      )
    }
  }

  private fun previewTestsSource(
    namespace: String,
    className: String,
    renderingMode: String,
    includePreviewParameters: Boolean,
    accessibility: Boolean
  ): String {
    val accessibilityImport =
      if (accessibility) "\nimport app.cash.paparazzi.accessibility.AccessibilityRenderExtension" else ""
    val renderExtensions = if (accessibility) ",\n    renderExtensions = setOf(AccessibilityRenderExtension())" else ""
    val filter = if (includePreviewParameters) "" else "\n        .filterIsInstance<PaparazziPreviewData.Default>()"
    return """
    |package $namespace
    |
    |import app.cash.paparazzi.Paparazzi$accessibilityImport
    |import app.cash.paparazzi.preview.DefaultLocaleRule
    |import app.cash.paparazzi.preview.deviceConfig
    |import app.cash.paparazzi.preview.flatten
    |import app.cash.paparazzi.preview.runtime.PaparazziPreviewData
    |import app.cash.paparazzi.preview.runtime.PaparazziPreviewLocator
    |import app.cash.paparazzi.preview.snapshot
    |import com.android.ide.common.rendering.api.SessionParams.RenderingMode
    |import org.junit.Rule
    |import org.junit.Test
    |import org.junit.runner.RunWith
    |import org.junit.runners.Parameterized
    |
    |@RunWith(Parameterized::class)
    |class $className(private val preview: PaparazziPreviewData) {
    |  @get:Rule
    |  val paparazzi = Paparazzi(
    |    deviceConfig = preview.deviceConfig(),
    |    renderingMode = RenderingMode.$renderingMode,
    |    supportsRtl = true$renderExtensions
    |  )
    |
    |  @get:Rule
    |  val localeRule = DefaultLocaleRule(preview.preview.locale)
    |
    |  @Test
    |  fun preview() {
    |    paparazzi.snapshot(preview)
    |  }
    |
    |  companion object {
    |    @JvmStatic
    |    @Parameterized.Parameters(name = "{0}")
    |    fun data(): List<PaparazziPreviewData> =
    |      PaparazziPreviewLocator.previews(namespace = "$namespace")$filter
    |        .flatten()
    |  }
    |}
    |
    """.trimMargin()
  }
}
