package app.cash.paparazzi.preview.runtime

import com.google.common.truth.Truth.assertThat
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.net.URLClassLoader
import kotlin.reflect.KClass

class PaparazziPreviewLocatorTest {
  @get:Rule val temporaryFolder = TemporaryFolder()

  @After
  fun tearDown() {
    PaparazziPreviewLocator.reset()
  }

  @Test
  fun findsEveryRegisteredProvider() {
    val loader = classLoaderRegistering(AppProvider::class, LibraryProvider::class)

    assertThat(PaparazziPreviewLocator.providers(loader).map { it.manifestId })
      .containsExactly("app", "library")
  }

  @Test
  fun emptyWhenNothingIsRegistered() {
    assertThat(PaparazziPreviewLocator.providers(classLoaderRegistering())).isEmpty()
  }

  @Test
  fun sortsByNamespaceThenManifestId() {
    val loader = classLoaderRegistering(LibraryProvider::class, SecondAppProvider::class, AppProvider::class)

    assertThat(PaparazziPreviewLocator.providers(loader).map { "${it.namespace}/${it.manifestId}" })
      .containsExactly("com.example.app/app", "com.example.app/zebra", "com.example.library/library")
      .inOrder()
  }

  @Test
  fun deduplicatesProvidersRegisteredTwice() {
    val loader = classLoaderRegistering(AppProvider::class, AppProvider::class)

    assertThat(PaparazziPreviewLocator.providers(loader)).hasSize(1)
  }

  @Test
  fun cachesPerClassLoader() {
    val loader = classLoaderRegistering(AppProvider::class)

    assertThat(PaparazziPreviewLocator.providers(loader))
      .isSameInstanceAs(PaparazziPreviewLocator.providers(loader))
  }

  @Test
  fun resetClearsCache() {
    val loader = classLoaderRegistering(AppProvider::class)
    val first = PaparazziPreviewLocator.providers(loader)

    PaparazziPreviewLocator.reset()

    assertThat(PaparazziPreviewLocator.providers(loader)).isNotSameInstanceAs(first)
  }

  @Test
  fun previewsOnlyIncludesTheExactNamespace() {
    val loader = classLoaderRegistering(
      AppProvider::class,
      SecondAppProvider::class,
      NestedNamespaceProvider::class,
      SimilarNamespaceProvider::class,
      LibraryProvider::class
    )

    assertThat(PaparazziPreviewLocator.previews("com.example.app", loader).map { it.snapshotName })
      .containsExactly("app", "zebra")
      .inOrder()
  }

  @Test
  fun previewsEmptyForUnknownNamespace() {
    val loader = classLoaderRegistering(LibraryProvider::class)

    assertThat(PaparazziPreviewLocator.previews("com.example.app", loader)).isEmpty()
  }

  /**
   * A class loader whose only addition is a services file naming [providers]. The classes
   * themselves resolve through the parent, like generated providers do.
   */
  private fun classLoaderRegistering(vararg providers: KClass<out PaparazziPreviewProvider>): ClassLoader {
    val root = temporaryFolder.newFolder()
    File(root, "META-INF/services").apply { mkdirs() }
      .resolve(PaparazziPreviewProvider::class.java.name)
      .writeText(providers.joinToString("\n") { it.java.name })
    return URLClassLoader(arrayOf(root.toURI().toURL()), javaClass.classLoader)
  }

  abstract class FakeProvider(
    override val namespace: String,
    override val manifestId: String
  ) : PaparazziPreviewProvider {
    override fun previews(): List<PaparazziPreviewData> =
      listOf(
        PaparazziPreviewData.Default(
          snapshotName = manifestId,
          preview = PreviewData(),
          composable = {},
          previewWrapper = { it() }
        )
      )
  }

  class AppProvider : FakeProvider("com.example.app", "app")
  class SecondAppProvider : FakeProvider("com.example.app", "zebra")
  class NestedNamespaceProvider : FakeProvider("com.example.app.feature", "feature")
  class SimilarNamespaceProvider : FakeProvider("com.example.application", "similar")
  class LibraryProvider : FakeProvider("com.example.library", "library")
}
