package app.cash.paparazzi.accessibility

import java.awt.Color
import java.awt.Font
import java.awt.Point
import java.awt.RenderingHints
import java.awt.font.FontRenderContext
import java.awt.font.LineBreakMeasurer
import java.awt.font.TextAttribute
import java.awt.image.BufferedImage
import java.awt.image.DataBufferByte
import java.text.AttributedString
import java.text.BreakIterator
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.pow
import kotlin.math.roundToInt

/** Lay out and draw the legend with the JDK and a bundled font. */
internal class LegendFont(size: Float) {
  private data class Glyph(val id: Int, val x: Int, val y: Int)

  private val glyphs = mutableListOf<Glyph>()

  // Match the old legend's truncated size for advances and rounded size for rasterization.
  private val unkerned = typeface.deriveFont(size.toInt().toFloat())
  private val font = unkerned.deriveFont(
    mapOf(TextAttribute.KERNING to TextAttribute.KERNING_ON, TextAttribute.LIGATURES to TextAttribute.LIGATURES_ON)
  )
  private val rasterFont = typeface.deriveFont(size.roundToInt().toFloat())

  // Roboto's bounding box and ascender/descender in units per em (head and hhea tables).
  private val top = ceil(2163 * size / 2048).toInt()
  private val bottom = ceil(555 * size / 2048).toInt()
  private val lineHeight = (1900 * size / 2048).roundToInt() + (500 * size / 2048).roundToInt()

  fun layout(text: String, x: Float, y: Float, width: Int): Int {
    if (text.isEmpty()) return 0
    val chars = text.toCharArray()
    // Prevent kerning across spaces in both line measurement and glyph placement.
    val attributed = AttributedString(text, mapOf(TextAttribute.FONT to font))
    for (space in whitespace.findAll(text)) {
      attributed.addAttribute(TextAttribute.FONT, unkerned, space.range.first, space.range.last + 1)
    }
    val runs = attributed.iterator
    val lines = LineBreakMeasurer(attributed.iterator, BreakIterator.getLineInstance(Locale.ROOT), context)
    var height = top + bottom
    while (lines.position < text.length) {
      val end = lines.nextOffset(width.coerceAtLeast(1).toFloat())
      var pen = x
      while (runs.index < end) {
        val limit = minOf(runs.runLimit, end)
        val runFont = runs.getAttribute(TextAttribute.FONT) as Font
        val vector = runFont.layoutGlyphVector(context, chars, runs.index, limit, Font.LAYOUT_LEFT_TO_RIGHT)
        for (i in 0 until vector.numGlyphs) {
          val pos = vector.getGlyphPosition(i)
          glyphs +=
            Glyph(vector.getGlyphCode(i), (pen + pos.x).roundToInt(), (y + height - bottom + pos.y).roundToInt())
        }
        pen += vector.getGlyphPosition(vector.numGlyphs).x.toFloat()
        runs.setIndex(limit)
      }
      lines.position = end
      if (end < text.length) height += lineHeight
    }
    return height
  }

  fun draw(output: BufferedImage) {
    val mask = BufferedImage(output.width / 2, output.height, BufferedImage.TYPE_BYTE_GRAY)
    val graphics = mask.createGraphics()
    try {
      graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
      graphics.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON)
      graphics.color = Color.WHITE
      val ids = IntArray(glyphs.size) { glyphs[it].id }
      val vector = rasterFont.createGlyphVector(graphics.fontRenderContext, ids)
      glyphs.forEachIndexed { i, glyph ->
        vector.setGlyphPosition(i, Point(glyph.x - mask.width, glyph.y))
      }
      graphics.drawGlyphVector(vector, 0f, 0f)
    } finally {
      graphics.dispose()
    }
    val coverage = (mask.raster.dataBuffer as DataBufferByte).data
    for ((i, value) in coverage.withIndex()) {
      if (value.toInt() != 0) {
        output.setRGB(mask.width + i % mask.width, i / mask.width, grayscale[value.toInt() and 255])
      }
    }
  }

  private companion object {
    val context = FontRenderContext(null, true, false)
    val whitespace = Regex("""\s+""")
    val typeface = checkNotNull(LegendFont::class.java.getResourceAsStream("Roboto.ttf")).use {
      Font.createFont(Font.TRUETYPE_FONT, it)
    }

    // Black text on white, matching the display gamma used for grayscale glyph masks.
    val grayscale = IntArray(256) {
      val intensity = (255 * (1 - it / 255.0).pow(1 / 1.390625)).roundToInt()
      (0xff shl 24) or (intensity * 0x010101)
    }
  }
}
