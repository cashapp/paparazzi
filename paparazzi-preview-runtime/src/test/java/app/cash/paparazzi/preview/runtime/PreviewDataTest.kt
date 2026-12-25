package app.cash.paparazzi.preview.runtime

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PreviewDataTest {
  @Test
  fun emptyPreviewHasNoName() {
    assertThat(PreviewData().toString()).isEmpty()
  }

  @Test
  fun previewNameListsConfiguration() {
    val preview = PreviewData(
      fontScale = 1.5f,
      device = "id:pixel_6",
      widthDp = 320,
      heightDp = 640,
      uiMode = 0x20 or 0x01,
      locale = "ar",
      backgroundColor = "ffff0000"
    )

    assertThat(preview.toString())
      .isEqualTo("fs_1.5,Dark,Normal,pixel_6,w_320,h_640,ar,bg_ffff0000")
  }

  @Test
  fun previewNameUsesStudioFontScaleNames() {
    assertThat(PreviewData(fontScale = 0.85f).toString()).isEqualTo("SMALL")
    assertThat(PreviewData(fontScale = 1.15f).toString()).isEqualTo("LARGE")
    assertThat(PreviewData(fontScale = 1.3f).toString()).isEqualTo("LARGEST")
  }

  @Test
  fun previewNameReplacesSpacesInDeviceIds() {
    assertThat(PreviewData(device = "id:Nexus 7").toString()).isEqualTo("Nexus_7")
  }

  @Test
  fun previewParameterNameIncludesIndex() {
    assertThat(PreviewParameterData(name = "text", values = sequenceOf("a", "b"), index = 1).toString())
      .isEqualTo("text1")
  }
}
