package app.cash.paparazzi.internal.differs

import app.cash.paparazzi.Differ.DiffResult.Different
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.awt.image.BufferedImage
import java.awt.image.BufferedImage.TYPE_INT_ARGB_PRE

class RowDifferTest {
  @Test
  fun `matching rows clear the delta after a row with mixed differences`() {
    val expected = createImage(3, 2, 0xFF000000)
    val actual = createImage(3, 2, 0xFF000000)
    actual.setRGB(0, 0, 0xFF020000.toInt())
    actual.setRGB(1, 0, 0xFF000003.toInt())
    expected.setRGB(2, 0, 0x00123456)
    actual.setRGB(2, 0, 0x00654321)

    val tolerant = OffByTwo.compare(expected, actual) as Different
    assertThat(tolerant.numDifferentPixels).isEqualTo(1L)
    assertThat(tolerant.percentDifference).isEqualTo(0.065104164f)
    assertThat(tolerant.delta.getRGB(3, 0)).isEqualTo(0xFF0000FF.toInt())

    val exact = PixelPerfect.compare(expected, actual) as Different
    assertThat(exact.numDifferentPixels).isEqualTo(2L)
    assertThat(exact.percentDifference).isEqualTo(0.10850695f)
    assertThat(exact.delta.getRGB(3, 0)).isEqualTo(0xFF828080.toInt())

    for (result in listOf(tolerant, exact)) {
      val delta = result.delta
      assertThat(delta.getRGB(4, 0)).isEqualTo(0xFF808083.toInt())
      assertThat(delta.getRGB(5, 0)).isEqualTo(0x00808080)
      for (x in 3..5) assertThat(delta.getRGB(x, 1)).isEqualTo(0x00808080)
      assertThat(delta.getRGB(0, 0)).isEqualTo(expected.getRGB(0, 0))
      assertThat(delta.getRGB(6, 0)).isEqualTo(actual.getRGB(0, 0))
    }
  }

  @Test
  fun `unequal dimensions pad premultiplied subimages with transparent gray`() {
    val expected = BufferedImage(3, 4, TYPE_INT_ARGB_PRE).getSubimage(1, 1, 1, 2)
    val actual = createImage(2, 1, 0xFF808080)
    expected.setRGB(0, 0, 0x80402010.toInt())
    actual.setRGB(0, 0, 0x80402010.toInt())
    expected.setRGB(0, 1, 0xFF808080.toInt())

    for (differ in listOf(OffByTwo, PixelPerfect)) {
      val result = differ.compare(expected, actual) as Different
      assertThat(result.numDifferentPixels).isEqualTo(2L)
      // Only alpha differs, so use the changed pixel count relative to the actual image.
      assertThat(result.percentDifference).isEqualTo(100f)
      assertThat(result.delta.getRGB(1, 0)).isEqualTo(0x00808080)
      assertThat(result.delta.getRGB(2, 0)).isEqualTo(0x7F808080)
      assertThat(result.delta.getRGB(1, 1)).isEqualTo(0x7F808080)
      assertThat(result.delta.getRGB(2, 1)).isEqualTo(0x00808080)
    }
  }
}
