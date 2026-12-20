package app.cash.paparazzi.internal

import app.cash.paparazzi.internal.differs.OffByTwo
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.awt.image.BufferedImage
import java.awt.image.BufferedImage.TYPE_INT_ARGB
import java.awt.image.BufferedImage.TYPE_INT_ARGB_PRE

class ImageVerificationTest {
  @get:Rule
  val tempDir = TemporaryFolder()

  @Test
  fun `only exact pixels skip the differ`() {
    val expected = BufferedImage(2, 2, TYPE_INT_ARGB)
    val actual = BufferedImage(2, 2, TYPE_INT_ARGB_PRE)
    expected.setRGB(1, 1, 0xFF123456.toInt())
    actual.setRGB(1, 1, 0xFF123456.toInt())
    assertThat(expected.hasSamePixels(actual)).isTrue()

    // A one-channel difference is within OffByTwo's tolerance but still needs the differ.
    actual.setRGB(1, 1, 0xFF123457.toInt())
    assertThat(expected.hasSamePixels(actual)).isFalse()
    ImageUtils.assertImageSimilar("golden.png", expected, actual, 0.0, tempDir.root, OffByTwo)
  }

  @Test
  fun `premultiplied conversion exactly matches Java for every alpha and component`() {
    val image = BufferedImage(256, 256, TYPE_INT_ARGB_PRE)
    for (shift in listOf(0, 8, 16)) {
      for (alpha in 0..255) {
        val pixels = IntArray(256) { (alpha shl 24) or (it shl shift) }
        image.raster.setDataElements(0, alpha, 256, 1, pixels)
        val row = IntArray(256)
        image.readRow(alpha, row)
        assertThat(row).isEqualTo(image.getRGB(0, alpha, 256, 1, null, 0, 256))
      }
    }
  }
}
