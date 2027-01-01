package app.cash.paparazzi.accessibility

import android.view.View
import android.view.WindowManager.LayoutParams
import com.android.ide.common.rendering.api.ViewInfo
import java.awt.Color
import java.awt.Rectangle
import java.awt.image.BufferedImage

/** Read the final, attached hierarchy once, after the last draw and before the next frame. */
internal fun accessibilitySnapshot(content: View, windows: List<ViewInfo>, image: BufferedImage): BufferedImage {
  val base = content.rootView
  val roots = windows.mapNotNull { (it.viewObject as? View)?.rootView }
    .filter { it !== base && it.isAttachedToWindow && it.visibility == View.VISIBLE }
    .distinct()
    .asReversed() + content
  val collector = AccessibilityElementCollector()
  val layers = roots.map { root ->
    val highlights = collector.collect(listOf(root)).map {
      val bounds = it.displayBounds
      Highlight(bounds.left, bounds.top, bounds.right, bounds.bottom, it.color.rgb, it.legendText)
    }
    if (root === content) return@map HighlightLayer(highlights)

    val params = root.layoutParams as? LayoutParams
    val dim = if (params != null && params.flags and LayoutParams.FLAG_DIM_BEHIND != 0) {
      val color = Color(android.graphics.Color.toArgb(params.dimColor))
      Color(color.red, color.green, color.blue, (255 * params.dimAmount.coerceIn(0f, 1f)).toInt())
    } else {
      null
    }
    // Compose dialogs have transparent DecorViews, even around an opaque Surface. Approximate
    // bounded dimming windows by their frames, but never mask a whole translucent screen.
    val bounded = root.width < image.width || root.height < image.height
    val cover = if (root.isOpaque || (dim != null && bounded)) {
      val origin = IntArray(2).also(root::getLocationOnScreen)
      Rectangle(origin[0], origin[1], root.width, root.height)
    } else {
      null
    }
    HighlightLayer(highlights, cover, dim)
  }
  return AccessibilityImage.render(image, layers, content.resources.displayMetrics.density)
}
