package app.cash.paparazzi.plugin.test

import app.cash.paparazzi.Paparazzi
import app.cash.paparazzi.preview.DefaultLocaleRule
import app.cash.paparazzi.preview.deviceConfig
import app.cash.paparazzi.preview.flatten
import app.cash.paparazzi.preview.runtime.PaparazziPreviewData
import app.cash.paparazzi.preview.runtime.PaparazziPreviewLocator
import app.cash.paparazzi.preview.snapshot
import com.android.ide.common.rendering.api.SessionParams.RenderingMode
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

@RunWith(Parameterized::class)
class PreviewSnapshotTest(private val preview: PaparazziPreviewData) {
  @get:Rule
  val paparazzi = Paparazzi(
    deviceConfig = preview.deviceConfig(),
    renderingMode = RenderingMode.SHRINK,
    supportsRtl = true
  )

  @get:Rule
  val localeRule = DefaultLocaleRule(preview.preview.locale)

  @Test
  fun preview() {
    paparazzi.snapshot(preview)
  }

  companion object {
    @JvmStatic
    @Parameterized.Parameters(name = "{0}")
    fun data(): List<PaparazziPreviewData> =
      PaparazziPreviewLocator.previews(namespace = "app.cash.paparazzi.plugin.test").flatten()
  }
}
