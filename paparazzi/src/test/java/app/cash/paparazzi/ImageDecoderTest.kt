package app.cash.paparazzi

import android.graphics.ImageDecoder
import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileNotFoundException

class ImageDecoderTest {
  @get:Rule
  val paparazzi = Paparazzi(
    // The test resources are used as the assets, for their images
    environment = detectEnvironment().copy(
      allModuleAssetDirs = listOf(File(javaClass.classLoader.getResource("square.png")!!.toURI()).parent)
    )
  )

  @Test
  fun decodeBitmapFromAsset() {
    val source = ImageDecoder.createSource(paparazzi.context.assets, "horizontal.png")

    val bitmap = ImageDecoder.decodeBitmap(source)

    assertThat(bitmap.width).isEqualTo(12)
    assertThat(bitmap.height).isEqualTo(3)
  }

  @Test
  fun decodeBitmapFromAssetWithHeaderListener() {
    val source = ImageDecoder.createSource(paparazzi.context.assets, "horizontal.png")
    var headerSource: ImageDecoder.Source? = null

    val bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, decodedSource ->
      headerSource = decodedSource
      decoder.setTargetSize(info.size.width * 2, info.size.height * 2)
    }

    assertThat(headerSource).isSameInstanceAs(source)
    assertThat(bitmap.width).isEqualTo(24)
    assertThat(bitmap.height).isEqualTo(6)
  }

  @Test
  fun decodeDrawableFromAsset() {
    val source = ImageDecoder.createSource(paparazzi.context.assets, "vertical.png")

    val drawable = ImageDecoder.decodeDrawable(source)

    assertThat(drawable.intrinsicWidth).isEqualTo(3)
    assertThat(drawable.intrinsicHeight).isEqualTo(12)
  }

  @Test
  fun decodeMissingAssetThrowsFileNotFoundException() {
    val source = ImageDecoder.createSource(paparazzi.context.assets, "missing.png")

    assertThrows(FileNotFoundException::class.java) {
      ImageDecoder.decodeBitmap(source)
    }
  }
}
