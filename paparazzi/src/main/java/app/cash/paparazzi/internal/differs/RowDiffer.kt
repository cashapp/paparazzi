package app.cash.paparazzi.internal.differs

import app.cash.paparazzi.Differ
import app.cash.paparazzi.Differ.DiffResult
import app.cash.paparazzi.internal.readRow
import java.awt.image.BufferedImage
import kotlin.math.abs

private const val TRANSPARENT = 0x00808080

internal class RowDiffer(private val offByTwo: Boolean) : Differ {
  override fun compare(expected: BufferedImage, actual: BufferedImage): DiffResult {
    val width = maxOf(expected.width, actual.width)
    val height = maxOf(expected.height, actual.height)
    val image = BufferedImage(expected.width + width + actual.width, height, BufferedImage.TYPE_INT_ARGB)
    val left = IntArray(width)
    val right = IntArray(width)
    val counts = LongArray(3)
    var delta = 0L
    var different = 0L
    var similar = 0L
    for (y in 0 until height) {
      expected.readPadded(y, left)
      actual.readPadded(y, right)
      // Reuse the expected row as the delta row.
      diff(left, right, offByTwo, counts)
      delta += counts[0]
      different += counts[1]
      similar += counts[2]
      image.raster.setDataElements(expected.width, y, width, 1, left)
    }

    val g = image.createGraphics()
    try {
      g.drawImage(expected, 0, 0, null)
      g.drawImage(actual, expected.width + width, 0, null)
    } finally {
      g.dispose()
    }

    if (different == 0L) {
      return if (similar > 0) DiffResult.Similar(image, similar) else DiffResult.Identical(image)
    }
    val area = actual.width.toLong() * actual.height
    val percent = if (delta == 0L) {
      different * 100 / area.toFloat()
    } else {
      (delta * 100 / (area * 3 * 256).toDouble()).toFloat()
    }
    return DiffResult.Different(image, percent, different)
  }

  private fun BufferedImage.readPadded(y: Int, row: IntArray) {
    if (y < height) {
      readRow(y, row)
      if (width < row.size) row.fill(TRANSPARENT, width)
    } else {
      row.fill(TRANSPARENT)
    }
  }
}

private fun diff(left: IntArray, right: IntArray, offByTwo: Boolean, counts: LongArray) {
  var delta = 0L
  var different = 0L
  var similar = 0L
  if (left.contentEquals(right)) {
    left.fill(TRANSPARENT)
  } else {
    for (x in left.indices) {
      val a = left[x]
      val b = right[x]
      if (a == b || (a or b) ushr 24 == 0) {
        left[x] = TRANSPARENT
        continue
      }

      val r = (b ushr 16 and 255) - (a ushr 16 and 255)
      val g = (b ushr 8 and 255) - (a ushr 8 and 255)
      val blue = (b and 255) - (a and 255)
      val alphaA = a ushr 24
      val alphaB = b ushr 24
      if (offByTwo && abs(r) <= 2 && abs(g) <= 2 && abs(blue) <= 2 && abs(alphaB - alphaA) <= 2) {
        similar++
        left[x] = 0xFF0000FF.toInt()
      } else {
        different++
        delta += abs(r) + abs(g) + abs(blue)
        left[x] = ((alphaA + alphaB) / 2 shl 24) or
          ((128 + r and 255) shl 16) or ((128 + g and 255) shl 8) or (128 + blue and 255)
      }
    }
  }
  counts[0] = delta
  counts[1] = different
  counts[2] = similar
}
