package app.cash.paparazzi.plugin.test

import app.cash.paparazzi.preview.runtime.PaparazziPreviewLocator
import org.junit.Assert.assertEquals
import org.junit.Test

class PreviewLocatorTest {
  @Test
  fun findsEveryGeneratedManifest() {
    assertEquals(
      listOf("Previews", "feature.Previews"),
      PaparazziPreviewLocator.providers().map { it.manifestId }
    )
  }

  @Test
  fun returnsThePreviewsOfEveryManifest() {
    assertEquals(
      previewsPaparazziPreviews + feature_PreviewsPaparazziPreviews,
      PaparazziPreviewLocator.previews(namespace = "app.cash.paparazzi.plugin.test")
    )
  }
}
