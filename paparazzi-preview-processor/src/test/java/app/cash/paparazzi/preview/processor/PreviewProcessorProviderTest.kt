@file:OptIn(ExperimentalCompilerApi::class)

package app.cash.paparazzi.preview.processor

import com.google.common.truth.Truth.assertThat
import com.tschuchort.compiletesting.KotlinCompilation
import com.tschuchort.compiletesting.SourceFile
import com.tschuchort.compiletesting.configureKsp
import com.tschuchort.compiletesting.kspIncremental
import com.tschuchort.compiletesting.kspProcessorOptions
import org.jetbrains.kotlin.compiler.plugin.ExperimentalCompilerApi
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class PreviewProcessorProviderTest {
  @get:Rule val temporaryFolder = TemporaryFolder()

  private val kspRoot: File
    get() = temporaryFolder.root.resolve("debug/ksp/sources")
  private val variantFile: File
    get() = kspRoot.resolve("resources/$TEST_NAMESPACE/paparazziVariant.txt")

  private val serviceFile: File
    get() = kspRoot.resolve("resources/META-INF/services/app.cash.paparazzi.preview.runtime.PaparazziPreviewProvider")

  private fun previewsFile(sourceFileKey: String): File =
    kspRoot.resolve("kotlin/$TEST_NAMESPACE/${sourceFileKey}PaparazziPreviews.kt")

  @Test
  fun noAnnotatedPreviews() {
    val compilation = prepareCompilation(
      SourceFile.kotlin(
        "SamplePreview.kt",
        """
        package test

        import androidx.compose.runtime.Composable
        import androidx.compose.ui.tooling.preview.Preview
        import app.cash.paparazzi.annotations.Paparazzi

        @Preview
        @Composable
        fun SamplePreview() = Unit
        """.trimIndent()
      )
    )
    val result = compilation.compile()

    assertThat(result.exitCode).isEqualTo(KotlinCompilation.ExitCode.OK)
    assertThat(result.messages).contains("i: [ksp] No functions found with @Paparazzi annotation.")
    // Assertion for variant has "sources" as we can't specify the variant name in testing KSP
    assertThat(variantFile.readText()).isEqualTo("sources")
    assertThat(serviceFile.exists()).isFalse()
  }

  @Test
  fun simplePreview() {
    val compilation = prepareCompilation(
      SourceFile.kotlin(
        "SamplePreview.kt",
        """
        package test

        import androidx.compose.runtime.Composable
        import androidx.compose.ui.tooling.preview.Preview
        import app.cash.paparazzi.annotations.Paparazzi

        @Paparazzi
        @Preview
        @Composable
        fun SamplePreview() = Unit
        """.trimIndent()
      )
    )
    val result = compilation.compile()

    assertThat(result.exitCode).isEqualTo(KotlinCompilation.ExitCode.OK)
    // Assertion for variant has "sources" as we can't specify the variant name in testing KSP
    assertThat(variantFile.readText()).isEqualTo("sources")
    assertThat(previewsFile("SamplePreview").readText())
      .isEqualTo(
        """
        package test

        internal val samplePreviewPaparazziPreviews = listOf<app.cash.paparazzi.preview.runtime.PaparazziPreviewData>(
          app.cash.paparazzi.preview.runtime.PaparazziPreviewData.Default(
            snapshotName = "SamplePreview_SamplePreview",
            composable = { test.SamplePreview() },
            preview = app.cash.paparazzi.preview.runtime.PreviewData(
            ),
            previewWrapper = { it() },
          ),
        )

        public class SamplePreviewPaparazziPreviewProvider : app.cash.paparazzi.preview.runtime.PaparazziPreviewProvider {
          override val namespace: String = "test"
          override val manifestId: String = "SamplePreview"
          override fun previews(): List<app.cash.paparazzi.preview.runtime.PaparazziPreviewData> = samplePreviewPaparazziPreviews
        }
        """.trimIndent()
      )
    assertThat(serviceFile.readText()).isEqualTo("test.SamplePreviewPaparazziPreviewProvider\n")
  }

  @Test
  fun privatePreview() {
    val compilation = prepareCompilation(
      SourceFile.kotlin(
        "SamplePreview.kt",
        """
        package test

        import androidx.compose.runtime.Composable
        import androidx.compose.ui.tooling.preview.Preview
        import app.cash.paparazzi.annotations.Paparazzi

        @Paparazzi
        @Preview
        @Composable
        private fun SamplePreview() = Unit
        """.trimIndent()
      )
    )
    val result = compilation.compile()

    assertThat(result.exitCode).isEqualTo(KotlinCompilation.ExitCode.COMPILATION_ERROR)
    assertThat(result.messages)
      .contains("test.SamplePreview is private. Make it internal or public to generate a snapshot.")
  }

  @Test
  fun previewParameters() {
    val compilation = prepareCompilation(
      SourceFile.kotlin(
        "SamplePreview.kt",
        """
        package test

        import androidx.compose.runtime.Composable
        import androidx.compose.ui.tooling.preview.Preview
        import androidx.compose.ui.tooling.preview.PreviewParameter
        import androidx.compose.ui.tooling.preview.PreviewParameterProvider
        import app.cash.paparazzi.annotations.Paparazzi

        @Paparazzi
        @Preview
        @Composable
        fun ObjectProviderPreview(
          @PreviewParameter(ObjectProvider::class) text: String,
        ) = Unit

        @Paparazzi
        @Preview
        @Composable
        fun ClassProviderPreview(
          @PreviewParameter(ClassProvider::class) count: Int,
        ) = Unit

        object ObjectProvider : PreviewParameterProvider<String> {
          override val values: Sequence<String> = sequenceOf("a", "b")
        }

        class ClassProvider : PreviewParameterProvider<Int> {
          override val values: Sequence<Int> = sequenceOf(1, 2, 3)
        }
        """.trimIndent()
      )
    )
    val result = compilation.compile()

    assertThat(result.exitCode).isEqualTo(KotlinCompilation.ExitCode.OK)
    assertThat(previewsFile("SamplePreview").readText())
      .startsWith(
        """
        package test

        internal val samplePreviewPaparazziPreviews = listOf<app.cash.paparazzi.preview.runtime.PaparazziPreviewData>(
          app.cash.paparazzi.preview.runtime.PaparazziPreviewData.Provider(
            snapshotName = "SamplePreview_ObjectProviderPreview",
            composable = { test.ObjectProviderPreview(it) },
            previewParameter = app.cash.paparazzi.preview.runtime.PreviewParameterData(
              name = "text",
              values = test.ObjectProvider.values,
            ),
            preview = app.cash.paparazzi.preview.runtime.PreviewData(
            ),
            previewWrapper = { it() },
          ),
          app.cash.paparazzi.preview.runtime.PaparazziPreviewData.Provider(
            snapshotName = "SamplePreview_ClassProviderPreview",
            composable = { test.ClassProviderPreview(it) },
            previewParameter = app.cash.paparazzi.preview.runtime.PreviewParameterData(
              name = "count",
              values = test.ClassProvider().values,
            ),
            preview = app.cash.paparazzi.preview.runtime.PreviewData(
            ),
            previewWrapper = { it() },
          ),
        )
        """.trimIndent()
      )
  }

  @Test
  fun previewParameterLimit() {
    val compilation = prepareCompilation(
      SourceFile.kotlin(
        "SamplePreview.kt",
        """
        package test

        import androidx.compose.runtime.Composable
        import androidx.compose.ui.tooling.preview.Preview
        import androidx.compose.ui.tooling.preview.PreviewParameter
        import androidx.compose.ui.tooling.preview.PreviewParameterProvider
        import app.cash.paparazzi.annotations.Paparazzi

        @Paparazzi
        @Preview
        @Composable
        fun LimitedPreview(
          @PreviewParameter(ClassProvider::class, limit = 2) count: Int,
        ) = Unit

        class ClassProvider : PreviewParameterProvider<Int> {
          override val values: Sequence<Int> = sequenceOf(1, 2, 3)
        }
        """.trimIndent()
      )
    )
    val result = compilation.compile()

    assertThat(result.exitCode).isEqualTo(KotlinCompilation.ExitCode.OK)
    assertThat(previewsFile("SamplePreview").readText())
      .contains("values = test.ClassProvider().values.take(2),")
  }

  @Test
  fun multiplePreviews() {
    val compilation = prepareCompilation(
      SourceFile.kotlin(
        "SamplePreview.kt",
        """
        package test

        import androidx.compose.runtime.Composable
        import androidx.compose.ui.tooling.preview.Preview
        import app.cash.paparazzi.annotations.Paparazzi

        @Paparazzi
        @Preview
        @Preview(
           name = "Night Pixel 4",
           uiMode = 0x20, // uiMode maps to android.content.res.Configuration.UI_MODE_NIGHT_YES
           device = "id:pixel_4"
        )
        @Composable
        fun SamplePreview() = Unit
        """.trimIndent()
      )
    )
    val result = compilation.compile()

    assertThat(result.exitCode).isEqualTo(KotlinCompilation.ExitCode.OK)
    assertThat(previewsFile("SamplePreview").readText())
      .startsWith(
        """
        package test

        internal val samplePreviewPaparazziPreviews = listOf<app.cash.paparazzi.preview.runtime.PaparazziPreviewData>(
          app.cash.paparazzi.preview.runtime.PaparazziPreviewData.Default(
            snapshotName = "SamplePreview_SamplePreview",
            composable = { test.SamplePreview() },
            preview = app.cash.paparazzi.preview.runtime.PreviewData(
            ),
            previewWrapper = { it() },
          ),
          app.cash.paparazzi.preview.runtime.PaparazziPreviewData.Default(
            snapshotName = "SamplePreview_SamplePreview",
            composable = { test.SamplePreview() },
            preview = app.cash.paparazzi.preview.runtime.PreviewData(
              device = "id:pixel_4",
              uiMode = 32,
            ),
            previewWrapper = { it() },
          ),
        )
        """.trimIndent()
      )
  }

  @Test
  fun previewConfiguration() {
    val compilation = prepareCompilation(
      SourceFile.kotlin(
        "SamplePreview.kt",
        """
        package test

        import androidx.compose.runtime.Composable
        import androidx.compose.ui.tooling.preview.Preview
        import app.cash.paparazzi.annotations.Paparazzi

        @Paparazzi
        @Preview(
          fontScale = 1.5f,
          device = "id:pixel_6",
          widthDp = 320,
          heightDp = 640,
          uiMode = 0x21,
          locale = "ar",
          showBackground = true,
          backgroundColor = 0xFFFF0000
        )
        // Ignored, matching Android Studio: backgroundColor needs showBackground.
        @Preview(backgroundColor = 0xFF00FF00)
        // showBackground without backgroundColor defaults the color to 0x0.
        @Preview(showBackground = true)
        @Composable
        fun SamplePreview() = Unit
        """.trimIndent()
      )
    )
    val result = compilation.compile()

    assertThat(result.exitCode).isEqualTo(KotlinCompilation.ExitCode.OK)
    val previews = previewsFile("SamplePreview").readText()
    assertThat(previews).contains(
      """
      |    preview = app.cash.paparazzi.preview.runtime.PreviewData(
      |      fontScale = 1.5f,
      |      device = "id:pixel_6",
      |      widthDp = 320,
      |      heightDp = 640,
      |      uiMode = 33,
      |      locale = "ar",
      |      backgroundColor = "ffff0000",
      |    ),
      """.trimMargin()
    )
    assertThat(previews).contains(
      """
      |    preview = app.cash.paparazzi.preview.runtime.PreviewData(
      |      backgroundColor = "0",
      |    ),
      """.trimMargin()
    )
    assertThat(previews).doesNotContain("ff00ff00")
  }

  @Test
  fun multiPreviewAnnotation() {
    val compilation = prepareCompilation(
      SourceFile.kotlin(
        "SamplePreview.kt",
        """
        package test

        import androidx.compose.runtime.Composable
        import androidx.compose.ui.tooling.preview.Preview
        import app.cash.paparazzi.annotations.Paparazzi

        @Preview(name = "Light", uiMode = 0x10)
        @Preview(name = "Dark", uiMode = 0x20)
        annotation class LightDarkPreviews

        @Paparazzi
        @LightDarkPreviews
        @Composable
        fun SamplePreview() = Unit
        """.trimIndent()
      )
    )
    val result = compilation.compile()

    assertThat(result.exitCode).isEqualTo(KotlinCompilation.ExitCode.OK)
    val previews = previewsFile("SamplePreview").readText()
    assertThat(previews).contains("uiMode = 16,")
    assertThat(previews).contains("uiMode = 32,")
  }

  @Test
  fun previewWrapper() {
    val compilation = prepareCompilation(
      SourceFile.kotlin(
        "SamplePreview.kt",
        """
        package test

        import androidx.compose.runtime.Composable
        import androidx.compose.ui.tooling.preview.Preview
        import androidx.compose.ui.tooling.preview.PreviewWrapper
        import androidx.compose.ui.tooling.preview.PreviewWrapperProvider
        import app.cash.paparazzi.annotations.Paparazzi

        class ClassWrapper : PreviewWrapperProvider {
          @Composable
          override fun Wrap(content: @Composable () -> Unit) = content()
        }

        object ObjectWrapper : PreviewWrapperProvider {
          @Composable
          override fun Wrap(content: @Composable () -> Unit) = content()
        }

        @Paparazzi
        @Preview
        @PreviewWrapper(ClassWrapper::class)
        @Composable
        fun ClassWrapped() = Unit

        @Paparazzi
        @Preview
        @PreviewWrapper(ObjectWrapper::class)
        @Composable
        fun ObjectWrapped() = Unit
        """.trimIndent()
      )
    )
    val result = compilation.compile()

    assertThat(result.exitCode).isEqualTo(KotlinCompilation.ExitCode.OK)
    val previews = previewsFile("SamplePreview").readText()
    assertThat(previews).contains("previewWrapper = { content -> test.ClassWrapper().Wrap(content) },")
    assertThat(previews).contains("previewWrapper = { content -> test.ObjectWrapper.Wrap(content) },")
  }

  @Test
  fun readableFunctionName() {
    val compilation = prepareCompilation(
      SourceFile.kotlin(
        "SamplePreview.kt",
        """
        package test

        import androidx.compose.runtime.Composable
        import androidx.compose.ui.tooling.preview.Preview
        import app.cash.paparazzi.annotations.Paparazzi

        @Paparazzi
        @Preview
        @Composable
        fun `Sample preview`() = Unit
        """.trimIndent()
      )
    )
    val result = compilation.compile()

    assertThat(result.exitCode).isEqualTo(KotlinCompilation.ExitCode.OK)
    assertThat(previewsFile("SamplePreview").readText())
      .contains("composable = { test.`Sample preview`() },")
  }

  @Test
  fun oneFilePerSourceFile() {
    val compilation = prepareCompilation(
      SourceFile.kotlin(
        "Buttons.kt",
        """
        package test

        import androidx.compose.runtime.Composable
        import androidx.compose.ui.tooling.preview.Preview
        import app.cash.paparazzi.annotations.Paparazzi

        @Paparazzi
        @Preview
        @Composable
        fun ButtonPreview() = Unit
        """.trimIndent()
      ),
      SourceFile.kotlin(
        "feature/Buttons.kt",
        """
        package test.feature

        import androidx.compose.runtime.Composable
        import androidx.compose.ui.tooling.preview.Preview
        import app.cash.paparazzi.annotations.Paparazzi

        @Paparazzi
        @Preview
        @Composable
        fun FeatureButtonPreview() = Unit
        """.trimIndent()
      )
    )
    val result = compilation.compile()

    assertThat(result.exitCode).isEqualTo(KotlinCompilation.ExitCode.OK)
    assertThat(previewsFile("Buttons").readText())
      .contains("internal val buttonsPaparazziPreviews")
    assertThat(previewsFile("Buttons").readText())
      .contains("snapshotName = \"Buttons_ButtonPreview\",")
    assertThat(previewsFile("feature_Buttons").readText())
      .contains("internal val feature_ButtonsPaparazziPreviews")
    assertThat(previewsFile("feature_Buttons").readText())
      .contains("snapshotName = \"feature_Buttons_FeatureButtonPreview\",")
    assertThat(previewsFile("feature_Buttons").readText())
      .contains("override val manifestId: String = \"feature.Buttons\"")
    assertThat(serviceFile.readLines())
      .containsExactly("test.ButtonsPaparazziPreviewProvider", "test.feature_ButtonsPaparazziPreviewProvider")
      .inOrder()
  }

  @Test
  fun metaAnnotation() {
    val compilation = prepareCompilation(
      SourceFile.kotlin(
        "SamplePreview.kt",
        """
        package test

        import androidx.compose.runtime.Composable
        import androidx.compose.ui.tooling.preview.Preview
        import app.cash.paparazzi.annotations.Paparazzi

        @Paparazzi
        @Preview(name = "Light", uiMode = 0x10)
        @Preview(name = "Dark", uiMode = 0x20)
        annotation class Snapshot

        @Snapshot
        annotation class NestedSnapshot

        @Snapshot
        @Composable
        fun SamplePreview() = Unit

        @NestedSnapshot
        @Composable
        fun NestedPreview() = Unit

        @Preview
        @Composable
        fun NotSnapshotted() = Unit
        """.trimIndent()
      )
    )
    val result = compilation.compile()

    assertThat(result.exitCode).isEqualTo(KotlinCompilation.ExitCode.OK)
    val previews = previewsFile("SamplePreview").readText()
    assertThat(Regex("composable = \\{ test.SamplePreview\\(\\) }").findAll(previews).count()).isEqualTo(2)
    assertThat(Regex("composable = \\{ test.NestedPreview\\(\\) }").findAll(previews).count()).isEqualTo(2)
    assertThat(previews).doesNotContain("NotSnapshotted")
  }

  @Test
  fun metaAnnotationFromDependency() {
    val library = KotlinCompilation().apply {
      workingDir = temporaryFolder.newFolder("library")
      inheritClassPath = true
      sources = COMPOSE_SOURCES + PAPARAZZI_ANNOTATION_SOURCE + SourceFile.kotlin(
        "Snapshot.kt",
        """
        package library

        import androidx.compose.ui.tooling.preview.Preview
        import app.cash.paparazzi.annotations.Paparazzi

        @Paparazzi
        @Preview(name = "Light", uiMode = 0x10)
        @Preview(name = "Dark", uiMode = 0x20)
        annotation class Snapshot
        """.trimIndent()
      )
      kotlincArguments = listOf("-Xjvm-default=all")
    }.compile()
    assertThat(library.exitCode).isEqualTo(KotlinCompilation.ExitCode.OK)

    val compilation = prepareCompilation(
      SourceFile.kotlin(
        "SamplePreview.kt",
        """
        package test

        import androidx.compose.runtime.Composable
        import library.Snapshot

        @Snapshot
        @Composable
        fun SamplePreview() = Unit
        """.trimIndent()
      )
    ).apply {
      classpaths += library.outputDirectory
    }
    val result = compilation.compile()

    assertThat(result.exitCode).isEqualTo(KotlinCompilation.ExitCode.OK)
    val previews = previewsFile("SamplePreview").readText()
    assertThat(previews).contains("uiMode = 16,")
    assertThat(previews).contains("uiMode = 32,")
  }

  private fun prepareCompilation(vararg sourceFiles: SourceFile): KotlinCompilation =
    KotlinCompilation()
      .apply {
        workingDir = File(temporaryFolder.root, "debug")
        inheritClassPath = true
        sources =
          sourceFiles.asList() + COMPOSE_SOURCES + PAPARAZZI_ANNOTATION_SOURCE + PAPARAZZI_PREVIEW_RUNTIME_SOURCES
        verbose = false
        // Needed for @PreviewParameterProvider annotation that uses `@JvmDefaultWithCompatibility`
        kotlincArguments = listOf("-Xjvm-default=all")

        configureKsp {
          allWarningsAsErrors = true
          kspProcessorOptions += "app.cash.paparazzi.preview.namespace" to TEST_NAMESPACE
          kspIncremental = true
          symbolProcessorProviders += PreviewProcessorProvider()
        }
      }

  private companion object {
    private const val TEST_NAMESPACE = "test"
    private val COMPOSE_SOURCES =
      listOf(
        SourceFile.kotlin(
          "Composable.kt",
          """
          package androidx.compose.runtime

          @Retention(AnnotationRetention.BINARY)
          @Target(
              AnnotationTarget.FUNCTION,
              AnnotationTarget.TYPE,
              AnnotationTarget.TYPE_PARAMETER,
              AnnotationTarget.PROPERTY_GETTER
          )
          annotation class Composable
          """.trimIndent()
        ),
        SourceFile.kotlin(
          "PreviewAnnotation.kt",
          """
          package androidx.compose.ui.tooling.preview

          @Retention(AnnotationRetention.BINARY)
          @Target(
              AnnotationTarget.ANNOTATION_CLASS,
              AnnotationTarget.FUNCTION
          )
          @Repeatable
          annotation class Preview(
            val name: String = "",
            val group: String = "",
            val apiLevel: Int = -1,
            val widthDp: Int = -1,
            val heightDp: Int = -1,
            val locale: String = "",
            val fontScale: Float = 1f,
            val showSystemUi: Boolean = false,
            val showBackground: Boolean = false,
            val backgroundColor: Long = 0,
            val uiMode: Int = 0,
            val device: String = "",
            val wallpaper: Int = 0,
          )
          """.trimIndent()
        ),
        SourceFile.kotlin(
          "PreviewParameter.kt",
          """
          package androidx.compose.ui.tooling.preview

          import kotlin.jvm.JvmDefaultWithCompatibility
          import kotlin.reflect.KClass

          @JvmDefaultWithCompatibility
          interface PreviewParameterProvider<T> {
              val values: Sequence<T>
              val count get() = values.count()
          }

          annotation class PreviewParameter(
              val provider: KClass<out PreviewParameterProvider<*>>,
              val limit: Int = Int.MAX_VALUE
          )
          """.trimIndent()
        ),
        SourceFile.kotlin(
          "PreviewWrapper.kt",
          """
          package androidx.compose.ui.tooling.preview

          import androidx.compose.runtime.Composable
          import kotlin.reflect.KClass

          interface PreviewWrapperProvider {
              @Composable
              fun Wrap(content: @Composable () -> Unit)
          }

          @Retention(AnnotationRetention.BINARY)
          @Target(AnnotationTarget.FUNCTION, AnnotationTarget.ANNOTATION_CLASS)
          annotation class PreviewWrapper(val wrapper: KClass<out PreviewWrapperProvider>)
          """.trimIndent()
        )
      )

    private val PAPARAZZI_ANNOTATION_SOURCE =
      SourceFile.kotlin(
        "Paparazzi.kt",
        """
        package app.cash.paparazzi.annotations
        @Target(AnnotationTarget.ANNOTATION_CLASS, AnnotationTarget.FUNCTION)
        @Retention(AnnotationRetention.BINARY)
        annotation class Paparazzi
        """.trimIndent()
      )

    // Read as text: KSP rejects source paths on a different drive than its output on Windows.
    private val PAPARAZZI_PREVIEW_RUNTIME_SOURCES =
      File("../paparazzi-preview-runtime/src/main/java/app/cash/paparazzi/preview/runtime")
        .listFiles()!!
        .sorted()
        .map { SourceFile.kotlin(it.name, it.readText()) }
  }
}
