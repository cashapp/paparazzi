package app.cash.paparazzi.internal

import app.cash.paparazzi.internal.differs.OffByTwo
import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.awt.image.BufferedImage
import java.awt.image.BufferedImage.TYPE_INT_ARGB
import java.awt.image.BufferedImage.TYPE_INT_ARGB_PRE
import kotlin.random.Random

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
  fun `exact match rejects mismatched dimensions`() {
    assertThat(BufferedImage(2, 3, TYPE_INT_ARGB).hasSamePixels(BufferedImage(3, 2, TYPE_INT_ARGB)))
      .isFalse()
  }

  @Test
  fun `premultiplied conversion exactly matches Java for every alpha and component`() {
    val image = BufferedImage(256, 256, TYPE_INT_ARGB_PRE)
    for (shift in listOf(0, 8, 16)) {
      for (alpha in 0..255) {
        val pixels = IntArray(256) { (alpha shl 24) or (it shl shift) }
        image.raster.setDataElements(0, alpha, 256, 1, pixels)
        val row = IntArray(256)
        readArgbRow(image, alpha, row)
        assertThat(row).isEqualTo(image.getRGB(0, alpha, 256, 1, null, 0, 256))
      }
    }
  }

  @Test
  fun `row reading respects image formats and subimage strides`() {
    val random = Random(1)
    for (type in 1..13) {
      val parent = BufferedImage(19, 23, type)
      for (y in 0 until parent.height) {
        for (x in 0 until parent.width) parent.setRGB(x, y, random.nextInt())
      }
      for (image in listOf(parent, parent.getSubimage(3, 4, 7, 11))) {
        for (y in 0 until image.height) {
          val row = IntArray(image.width)
          readArgbRow(image, y, row)
          assertThat(row).isEqualTo(image.getRGB(0, y, image.width, 1, null, 0, image.width))
        }
      }
    }
  }

  @Test
  fun `row reading matches Java after alpha data is coerced`() {
    for (type in listOf(TYPE_INT_ARGB, TYPE_INT_ARGB_PRE)) {
      val image = BufferedImage(256, 256, type)
      for (alpha in 0..255) {
        for (component in 0..255) {
          image.setRGB(component, alpha, (alpha shl 24) or (component * 0x010101))
        }
      }
      image.coerceData(!image.isAlphaPremultiplied)
      assertThat(image.type).isEqualTo(type)
      for (y in 0 until image.height) {
        val row = IntArray(image.width)
        readArgbRow(image, y, row)
        assertThat(row).isEqualTo(image.getRGB(0, y, image.width, 1, null, 0, image.width))
      }
    }
  }

  @Test
  fun `coerced premultiplied pixels still fail verification`() {
    val expected = BufferedImage(1, 1, TYPE_INT_ARGB).apply {
      setRGB(0, 0, 0x80404040.toInt())
    }
    val actual = BufferedImage(1, 1, TYPE_INT_ARGB).apply {
      setRGB(0, 0, 0x80808080.toInt())
      coerceData(true)
    }
    assertThrows(AssertionError::class.java) {
      ImageUtils.assertImageSimilar("golden.png", expected, actual, 0.0, tempDir.root, OffByTwo)
    }
  }

  @Test
  fun `coerced unpremultiplied pixels still fail verification`() {
    val expected = BufferedImage(1, 1, TYPE_INT_ARGB).apply {
      setRGB(0, 0, 0x80FFFFFF.toInt())
    }
    val actual = BufferedImage(1, 1, TYPE_INT_ARGB_PRE).apply {
      setRGB(0, 0, 0x80808080.toInt())
      coerceData(false)
    }
    assertThrows(AssertionError::class.java) {
      ImageUtils.assertImageSimilar("golden.png", expected, actual, 0.0, tempDir.root, OffByTwo)
    }
  }

  @Test
  fun `transparent size changes still fail verification`() {
    val expected = BufferedImage(3, 3, TYPE_INT_ARGB)
    val actual = BufferedImage(3, 5, TYPE_INT_ARGB)
    assertThrows(AssertionError::class.java) {
      ImageUtils.assertImageSimilar("golden.png", expected, actual, 100.0, tempDir.root, OffByTwo)
    }
  }

  @Test
  fun `golden conversion preserves existing alpha rounding`() {
    val expected = BufferedImage(16, 16, BufferedImage.TYPE_4BYTE_ABGR)
    for (y in 0 until 16) {
      for (x in 0 until 16) expected.setRGB(x, y, ((y * 16 + x) shl 24) or 0x123456)
    }
    val actual = BufferedImage(16, 16, TYPE_INT_ARGB)
    val g = actual.createGraphics()
    g.drawImage(expected, 0, 0, null)
    g.dispose()
    ImageUtils.assertImageSimilar("golden.png", expected, actual, 0.0, tempDir.root, OffByTwo)
    assertThat(tempDir.root.listFiles()).isEmpty()
  }
}
