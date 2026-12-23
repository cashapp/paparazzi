package app.cash.paparazzi.plugin.test.consumer

import app.cash.paparazzi.preview.runtime.PaparazziPreviewLocator
import org.junit.Assert.assertEquals
import org.junit.Test

class PreviewLocatorTest {
  @Test
  fun dependencyProvidersAreOnTheClasspath() {
    assertEquals(
      listOf("app.cash.paparazzi.plugin.test.consumer", "app.cash.paparazzi.plugin.test.library"),
      PaparazziPreviewLocator.providers().map { it.namespace }.distinct()
    )
  }

  @Test
  fun previewsAreScopedToTheNamespace() {
    assertEquals(
      listOf("MetaAnnotated_MetaAnnotatedPreview", "MetaAnnotated_MetaAnnotatedPreview", "Previews_ConsumerPreview"),
      PaparazziPreviewLocator.previews(namespace = "app.cash.paparazzi.plugin.test.consumer").map { it.snapshotName }
    )
  }

  @Test
  fun followsMetaAnnotationsFromDependencies() {
    assertEquals(
      listOf("MetaAnnotated_MetaAnnotatedPreview,Light", "MetaAnnotated_MetaAnnotatedPreview,Dark"),
      PaparazziPreviewLocator.previews(namespace = "app.cash.paparazzi.plugin.test.consumer")
        .filter { it.snapshotName.startsWith("MetaAnnotated") }
        .map { it.toString() }
    )
  }
}
