package app.cash.paparazzi.plugin.test

import app.cash.paparazzi.preview.runtime.PaparazziPreviewData
import app.cash.paparazzi.preview.runtime.PreviewData
import org.junit.Assert.assertEquals
import org.junit.Test

class GeneratedPreviewsTest {
  @Test
  fun generatesOneEntryPerPreview() {
    assertEquals(
      setOf(
        "Previews_Simple",
        "Previews_Configured,fs_1.5,Dark,Normal,pixel_6,fr",
        "Previews_Configured,w_200,h_100,bg_ff00ff00",
        "Previews_Parameterized,greeting0",
        "Previews_Wrapped",
        "Previews_Readable name"
      ),
      previewsPaparazziPreviews.map { it.toString() }.toSet()
    )
  }

  @Test
  fun capturesPreviewArguments() {
    val configured = previewsPaparazziPreviews.filter { it.snapshotName == "Previews_Configured" }.map { it.preview }
    assertEquals(
      setOf(
        PreviewData(fontScale = 1.5f, device = "id:pixel_6", uiMode = 0x21, locale = "fr"),
        PreviewData(widthDp = 200, heightDp = 100, backgroundColor = "ff00ff00")
      ),
      configured.toSet()
    )
  }

  @Test
  fun capturesPreviewParameterValues() {
    val parameterized = previewsPaparazziPreviews.filterIsInstance<PaparazziPreviewData.Provider<*>>().single()
    assertEquals("greeting", parameterized.previewParameter.name)
    assertEquals(listOf("Hello", "Hola"), parameterized.previewParameter.values.toList())
  }

  @Test
  fun separatesSourceFilesInSubPackages() {
    assertEquals(listOf("feature_Previews_Feature"), feature_PreviewsPaparazziPreviews.map { it.snapshotName })
  }
}
