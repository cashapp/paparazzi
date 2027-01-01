package app.cash.paparazzi.internal

import app.cash.paparazzi.Differ.DiffResult.Different
import app.cash.paparazzi.internal.ImageUtils.resize
import app.cash.paparazzi.internal.differs.DeltaE2000
import app.cash.paparazzi.internal.differs.Flip
import app.cash.paparazzi.internal.differs.Mssim
import app.cash.paparazzi.internal.differs.OffByTwo
import app.cash.paparazzi.internal.differs.PixelPerfect
import app.cash.paparazzi.internal.differs.Sift
import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.awt.Color
import java.awt.image.BufferedImage
import java.awt.image.BufferedImage.TYPE_INT_ARGB
import java.awt.image.BufferedImage.TYPE_INT_ARGB_PRE
import java.awt.image.BufferedImage.TYPE_INT_RGB
import java.io.File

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
  fun `every differ reports a size mismatch`() {
    val golden = BufferedImage(20, 10, TYPE_INT_ARGB)
    val image = BufferedImage(10, 20, TYPE_INT_ARGB)
    for (differ in listOf(OffByTwo, PixelPerfect, Mssim, Sift, Flip, DeltaE2000)) {
      val failureDir = tempDir.newFolder()
      val error = assertThrows(AssertionError::class.java) {
        ImageUtils.assertImageSimilar("golden.png", golden, image, 100.0, failureDir, differ)
      }
      assertThat(error).hasMessageThat().contains("Widths differ too much for golden.png: 20x10 vs 10x20")
      assertThat(File(failureDir, "delta-golden.png").exists()).isTrue()
    }
  }

  @Test
  fun `sift reports a size mismatch for short images`() {
    val short = BufferedImage(100, 3, TYPE_INT_ARGB)
    val tall = BufferedImage(100, 5, TYPE_INT_ARGB)
    for ((golden, image) in listOf(short to tall, tall to short)) {
      val error = assertThrows(AssertionError::class.java) {
        ImageUtils.assertImageSimilar("golden.png", golden, image, 100.0, tempDir.newFolder(), Sift)
      }
      assertThat(error).hasMessageThat().contains("Heights differ too much for golden.png")
    }
  }

  @Test
  fun `perceptual differs report an added edge`() {
    val golden = BufferedImage(20, 20, TYPE_INT_ARGB)
    golden.graphics.fillRect(4, 4, 8, 8)
    val image = golden.resize(20, 21)
    for (differ in listOf(Mssim, Sift, Flip, DeltaE2000)) {
      val (delta, percentDifference) = ImageUtils.compareImages(golden, image, differ)
      assertThat(percentDifference).isEqualTo(100f / 21)
      assertThat(delta.getRGB(0, 20)).isEqualTo(Color.WHITE.rgb)

      // A 1 px change can still pass within the configured tolerance.
      ImageUtils.assertImageSimilar("golden.png", golden, image, 5.0, tempDir.root, differ)
    }
  }

  @Test
  fun `perceptual differs count an added edge on top of other changes`() {
    val golden = BufferedImage(100, 100, TYPE_INT_RGB)
    val image = BufferedImage(100, 101, TYPE_INT_ARGB)
    image.graphics.drawImage(golden, 0, 0, null)
    image.graphics.fillRect(0, 0, 100, 6)
    for (differ in listOf(Flip, DeltaE2000)) {
      val result = differ.compare(golden, image) as Different
      assertThat(result.numDifferentPixels).isEqualTo(700)
      assertThat(result.percentDifference).isWithin(0.0001f).of(700 * 100f / 10100)
    }
  }

  @Test
  fun `a size change passes at exactly its share`() {
    val golden = BufferedImage(100, 99, TYPE_INT_RGB)
    val image = golden.resize(100, 100)
    image.graphics.fillRect(0, 0, 50, 11)
    image.graphics.fillRect(0, 99, 100, 1)
    for (differ in listOf(Flip, DeltaE2000)) {
      ImageUtils.assertImageSimilar("golden.png", golden, image, 6.5, tempDir.root, differ)
    }
  }

  @Test
  fun `sift counts only the added edge of a blank image`() {
    val golden = BufferedImage(20, 20, TYPE_INT_ARGB)
    val (_, percentDifference) = ImageUtils.compareImages(golden, golden.resize(20, 21), Sift)
    assertThat(percentDifference).isEqualTo(100f / 21)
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
