package app.cash.paparazzi.internal.interceptors

import android.content.res.AssetManager
import android.graphics.ImageDecoder
import net.bytebuddy.implementation.bind.annotation.Argument
import net.bytebuddy.implementation.bind.annotation.FieldValue
import net.bytebuddy.implementation.bind.annotation.This
import java.io.FileNotFoundException
import java.io.InputStream
import java.lang.reflect.InvocationTargetException

/**
 * Creates the decoder of `ImageDecoder.createSource(AssetManager, String)`.
 *
 * `ImageDecoder` casts the stream of the asset to `AssetManager.AssetInputStream`, a stream over a native asset, but Paparazzi
 * opens assets as files, so the cast throws a [ClassCastException]. This decodes the stream of the asset like any other
 * stream instead.
 */
internal object ImageDecoderAssetInterceptor {
  private val createFromStream by lazy {
    ImageDecoder::class.java.getDeclaredMethod(
      "createFromStream",
      InputStream::class.java,
      Boolean::class.javaPrimitiveType,
      Boolean::class.javaPrimitiveType,
      ImageDecoder.Source::class.java
    ).apply { isAccessible = true }
  }

  @JvmStatic
  fun intercept(
    @This source: ImageDecoder.Source,
    @FieldValue("mAssets") assets: AssetManager,
    @FieldValue("mFileName") fileName: String,
    @Argument(0) preferAnimation: Boolean
  ): ImageDecoder {
    // AssetManager.open is annotated @NonNull, but layoutlib returns null for a missing asset, where Android throws
    @Suppress("USELESS_ELVIS")
    val stream = assets.open(fileName) ?: throw FileNotFoundException(fileName)
    try {
      // With closeInputStream = true, the decoder closes the stream, or createFromStream does if it fails
      return createFromStream.invoke(null, stream, true, preferAnimation, source) as ImageDecoder
    } catch (e: InvocationTargetException) {
      throw e.targetException
    }
  }
}
