package app.cash.paparazzi.preview

import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.preview.runtime.PaparazziPreviewData
import app.cash.paparazzi.preview.runtime.PreviewData
import app.cash.paparazzi.preview.runtime.PreviewParameterData
import com.android.resources.LayoutDirection
import com.android.resources.NightMode
import com.android.resources.ScreenOrientation
import com.android.resources.UiMode
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.Description
import org.junit.runners.model.Statement
import java.util.Locale

class PreviewSnapshotsTest {
  @Test
  fun flattenExpandsPreviewParameters() {
    val previews = listOf(
      defaultPreview("first"),
      PaparazziPreviewData.Provider(
        snapshotName = "provider",
        preview = PreviewData(),
        composable = { _: String -> },
        previewParameter = PreviewParameterData(name = "text", values = sequenceOf("a", "b", "c")),
        previewWrapper = { it() }
      ),
      defaultPreview("last")
    )

    assertThat(previews.flatten().map { it.toString() })
      .containsExactly("first", "provider,text0", "provider,text1", "provider,text2", "last")
      .inOrder()
  }

  @Test
  fun deviceConfigDefaultsToPixel5() {
    assertThat(defaultPreview().deviceConfig()).isEqualTo(DeviceConfig.PIXEL_5)
  }

  @Test
  fun deviceConfigUsesDefaultForUnknownDevice() {
    assertThat(defaultPreview(preview = PreviewData(device = "spec:width=411dp,height=891dp")).deviceConfig())
      .isEqualTo(DeviceConfig.PIXEL_5)
  }

  @Test
  fun deviceConfigMapsStudioDeviceIds() {
    assertThat(deviceConfigFor("id:pixel_6")).isEqualTo(DeviceConfig.PIXEL_6)
    assertThat(deviceConfigFor("id:pixel_9_pro_fold")).isEqualTo(DeviceConfig.PIXEL_9_PRO_FOLD)
    assertThat(deviceConfigFor("id:Nexus 7")).isEqualTo(DeviceConfig.NEXUS_7)
    assertThat(deviceConfigFor("id:wearos_small_round")).isEqualTo(DeviceConfig.WEAR_OS_SMALL_ROUND)
  }

  @Test
  fun deviceConfigAppliesPreviewArguments() {
    val config = defaultPreview(
      preview = PreviewData(
        device = "id:pixel_4",
        widthDp = 200,
        heightDp = 100,
        fontScale = 1.5f,
        uiMode = 0x20 or 0x06,
        locale = "fr-CA"
      )
    ).deviceConfig()

    val density = DeviceConfig.PIXEL_4.density.dpiValue / 160f
    assertThat(config.screenWidth).isEqualTo((200 * density).toInt())
    assertThat(config.screenHeight).isEqualTo((100 * density).toInt())
    assertThat(config.orientation).isEqualTo(ScreenOrientation.LANDSCAPE)
    assertThat(config.density).isEqualTo(DeviceConfig.PIXEL_4.density)
    assertThat(config.fontScale).isEqualTo(1.5f)
    assertThat(config.uiMode).isEqualTo(UiMode.WATCH)
    assertThat(config.nightMode).isEqualTo(NightMode.NIGHT)
    assertThat(config.locale).isEqualTo("fr-rCA")
    assertThat(config.layoutDirection).isEqualTo(LayoutDirection.LTR)
  }

  @Test
  fun deviceConfigKeepsPortraitForTallPreviews() {
    val config = defaultPreview(preview = PreviewData(widthDp = 100, heightDp = 200)).deviceConfig()

    assertThat(config.orientation).isEqualTo(ScreenOrientation.PORTRAIT)
  }

  @Test
  fun deviceConfigUsesRtlForRtlLocales() {
    listOf("ar", "he", "fa", "ur").forEach { locale ->
      assertThat(defaultPreview(preview = PreviewData(locale = locale)).deviceConfig().layoutDirection)
        .isEqualTo(LayoutDirection.RTL)
    }
  }

  @Test
  fun defaultLocaleRuleSetsAndRestoresLocale() {
    val original = Locale.getDefault()
    var during: Locale? = null

    DefaultLocaleRule("ja-JP")
      .apply(
        object : Statement() {
          override fun evaluate() {
            during = Locale.getDefault()
          }
        },
        Description.EMPTY
      )
      .evaluate()

    assertThat(during).isEqualTo(Locale.JAPAN)
    assertThat(Locale.getDefault()).isEqualTo(original)
  }

  private fun defaultPreview(name: String = "preview", preview: PreviewData = PreviewData()) =
    PaparazziPreviewData.Default(
      snapshotName = name,
      preview = preview,
      composable = {},
      previewWrapper = { it() }
    )
}
