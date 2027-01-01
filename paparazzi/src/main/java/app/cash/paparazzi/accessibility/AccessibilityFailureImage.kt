package app.cash.paparazzi.accessibility

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.core.graphics.withClip
import androidx.core.graphics.withTranslation
import java.awt.image.BufferedImage
import java.awt.image.DataBufferInt
import kotlin.math.ceil

internal object AccessibilityFailureImage {
  fun render(context: Context, image: BufferedImage, frame: AccessibilityFrame): BufferedImage {
    // Cropped snapshots can be smaller than a single legend row.
    val legendWidth = maxOf(image.width, ceil(200 * context.resources.displayMetrics.density).toInt())
    val legend = AccessibilityOverlayDetailsView(context, preserveDuplicates = true).apply {
      updateElements(frame.elements)
    }
    val height = maxOf(image.height, legend.contentHeightForWidth(legendWidth))
    legend.layout(0, 0, legendWidth, height)

    // Draw over a copy of the unscaled capture. Element bounds are already in render coordinates.
    val width = image.width + legendWidth
    val result = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
    val pixels = (result.raster.dataBuffer as DataBufferInt).data
    image.getRGB(0, 0, image.width, image.height, pixels, 0, width)
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    try {
      bitmap.setPixels(pixels, 0, width, 0, 0, image.width, image.height)
      val canvas = Canvas(bitmap)
      canvas.withClip(0, 0, image.width, image.height) {
        AccessibilityOverlayDrawable().apply { updateElements(frame.elements) }.draw(this)
      }
      canvas.withTranslation(image.width.toFloat(), 0f) {
        legend.draw(this)
      }
      bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
      return result
    } finally {
      bitmap.recycle()
    }
  }
}
