package app.cash.paparazzi.accessibility

import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.ClipMode
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.Paint
import org.jetbrains.skia.PaintMode
import org.jetbrains.skia.RRect
import org.jetbrains.skia.Rect
import org.jetbrains.skiko.toBitmap
import java.awt.Color
import java.awt.Rectangle
import java.awt.image.BufferedImage
import java.awt.image.DataBufferInt
import java.nio.ByteBuffer
import java.nio.ByteOrder

internal data class Highlight(
  val left: Int,
  val top: Int,
  val right: Int,
  val bottom: Int,
  val color: Int,
  val text: String
)

/** Keep windows with no labels too. They can still obscure or dim lower layers. */
internal data class HighlightLayer(
  val highlights: List<Highlight>,
  val cover: Rectangle? = null,
  val dim: Color? = null
)

/** JVM-only compositor. Windows are supplied front to back, in legend order. */
internal object AccessibilityImage {
  fun render(image: BufferedImage, windows: List<HighlightLayer>, density: Float): BufferedImage {
    val output = BufferedImage(image.width * 2, image.height, BufferedImage.TYPE_INT_ARGB_PRE)
    // Use the RGBA raster pipeline. Skia's optimized BGRA path rounds translucent fills differently.
    val info = ImageInfo(output.width, output.height, ColorType.RGBA_8888, ColorAlphaType.PREMUL)
    val font = LegendFont(density * RenderSettings.DEFAULT_TEXT_SIZE)
    Bitmap().use { bitmap ->
      check(bitmap.allocPixels(info))
      Canvas(bitmap).use { canvas ->
        canvas.clear(Color.WHITE.rgb)
        image.toBitmap().use { check(canvas.writePixels(it, 0, 0)) }
        drawHighlights(canvas, image, windows)
        drawLegend(canvas, image, windows.flatMap { it.highlights }, density, font)
      }
      // Little-endian BGRA bytes are the packed ARGB ints expected by BufferedImage.
      val argb = info.withColorType(ColorType.BGRA_8888)
      val bytes = checkNotNull(bitmap.readPixels(argb, output.width * 4, 0, 0))
      val pixels = (output.raster.dataBuffer as DataBufferInt).data
      ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asIntBuffer().get(pixels)
    }
    font.draw(output)
    return output
  }

  private fun drawHighlights(canvas: Canvas, image: BufferedImage, windows: List<HighlightLayer>) {
    Paint().use { paint ->
      paint.strokeWidth = 2f
      for (index in windows.indices.reversed()) {
        val window = windows[index]
        val above = windows.subList(0, index).asReversed()
        canvas.save()
        val edge = if (index == windows.lastIndex) 0f else paint.strokeWidth / 2
        canvas.clipRect(Rect.makeWH(image.width + edge, image.height.toFloat()))
        for (layer in above) {
          layer.cover?.run {
            val frame = Rect.makeXYWH(x.toFloat(), y.toFloat(), width.toFloat(), height.toFloat())
            canvas.clipRect(frame, ClipMode.DIFFERENCE)
          }
        }
        for (element in window.highlights) {
          val bounds = with(element) { Rect.makeLTRB(left.toFloat(), top.toFloat(), right.toFloat(), bottom.toFloat()) }
          paint.color = above.fold(element.color) { color, layer -> layer.dim?.over(color) ?: color }
          paint.mode = PaintMode.FILL
          paint.isAntiAlias = true
          canvas.drawRect(bounds, paint)
          paint.mode = PaintMode.STROKE
          paint.isAntiAlias = false
          paint.alpha = RenderSettings.DEFAULT_RENDER_ALPHA * 2
          canvas.drawRect(bounds, paint)
        }
        canvas.restore()
      }
    }
  }

  // The capture already contains the dim. Apply it to the highlight RGB only, leaving
  // its alpha intact so the backdrop is not dimmed twice. Rounding the flattened
  // pixels before drawing can still shift a channel by one level.
  private fun Color.over(argb: Int): Int {
    val source = Color(argb, true)
    fun channel(value: Int, tint: Int) = (value * (255 - alpha) + tint * alpha + 127) / 255
    return Color(channel(source.red, red), channel(source.green, green), channel(source.blue, blue), source.alpha).rgb
  }

  private fun drawLegend(
    canvas: Canvas,
    image: BufferedImage,
    elements: List<Highlight>,
    density: Float,
    font: LegendFont
  ) {
    val margin = density * 8
    val size = density * RenderSettings.DEFAULT_RECT_SIZE
    val textX = margin * 1.5f + size
    var y = margin / 2
    Paint().use { paint ->
      paint.isAntiAlias = true
      for (element in elements) {
        if (y >= image.height) break
        paint.color = element.color
        canvas.drawRRect(RRect.makeXYWH(image.width + margin, y, size, size, size / 4), paint)
        val height = font.layout(element.text, image.width + textX, y, (image.width - textX).toInt())
        y += maxOf(size + margin, height.toFloat())
      }
    }
  }
}
