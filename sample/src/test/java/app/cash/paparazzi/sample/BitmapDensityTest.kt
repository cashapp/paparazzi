package app.cash.paparazzi.sample

import android.graphics.BitmapFactory
import android.graphics.Color
import android.widget.ImageView
import android.widget.LinearLayout
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.ide.common.rendering.api.SessionParams.RenderingMode
import org.junit.Rule
import org.junit.Test

class BitmapDensityTest {
  @get:Rule
  val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_3, renderingMode = RenderingMode.SHRINK)

  @Test
  fun bitmapDensityFollowsDeviceConfig() {
    fun decodeCamera() =
      paparazzi.resources.openRawResource(R.drawable.camera).use {
        BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = 4 })!!
      }

    val pixel3 = decodeCamera()
    paparazzi.unsafeUpdateConfig(deviceConfig = DeviceConfig.NEXUS_4)
    val nexus4 = decodeCamera()

    // On the Nexus 4, the 440 dpi bitmap should appear smaller than the 320 dpi bitmap.
    val cameras = LinearLayout(paparazzi.context).apply {
      setBackgroundColor(Color.WHITE)
      for (bitmap in listOf(pixel3, nexus4)) {
        val image = ImageView(context).apply {
          scaleType = ImageView.ScaleType.CENTER
          setImageBitmap(bitmap)
        }
        addView(image, nexus4.width, nexus4.height)
      }
    }
    paparazzi.snapshot(cameras)
  }
}
