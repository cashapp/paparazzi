package app.cash.paparazzi.accessibility

import app.cash.paparazzi.internal.PaparazziJson
import com.squareup.moshi.JsonAdapter

internal class AccessibilityHierarchyJsonSerializer {
  fun toHierarchyString(frame: AccessibilityFrame): String =
    hierarchyJsonAdapter.toJson(
      AccessibilityHierarchyJsonFrame(
        renderWidth = frame.width,
        renderHeight = frame.height,
        imageWidth = frame.imageWidth,
        imageHeight = frame.imageHeight,
        elements = frame.elements.map { it.toHierarchyJsonElement() }
      )
    )

  private fun AccessibilityElement.toHierarchyJsonElement(): AccessibilityHierarchyJsonElement {
    return AccessibilityHierarchyJsonElement(
      bounds = AccessibilityHierarchyBounds(
        left = displayBounds.left,
        top = displayBounds.top,
        right = displayBounds.right,
        bottom = displayBounds.bottom
      ),
      semantics = semantics.copy(
        // JSON numbers must be finite. Keep the other range properties for unbounded ranges.
        progress = semantics.progress?.let {
          it.copy(
            current = it.current?.takeIf(Float::isFinite),
            min = it.min?.takeIf(Float::isFinite),
            max = it.max?.takeIf(Float::isFinite)
          )
        }
      )
    )
  }

  private companion object {
    private val hierarchyJsonAdapter: JsonAdapter<AccessibilityHierarchyJsonFrame> =
      PaparazziJson.moshi
        .adapter(AccessibilityHierarchyJsonFrame::class.java)
        .indent("  ")

    // Bounds use pixels relative to the top-left of the unscaled render canvas. Consumers map
    // them to the captured image using imageWidth / renderWidth and imageHeight / renderHeight.
    data class AccessibilityHierarchyJsonFrame(
      val renderWidth: Int,
      val renderHeight: Int,
      val imageWidth: Int,
      val imageHeight: Int,
      val elements: List<AccessibilityHierarchyJsonElement>
    )

    data class AccessibilityHierarchyJsonElement(
      val bounds: AccessibilityHierarchyBounds,
      val semantics: AccessibilitySemantics
    )

    data class AccessibilityHierarchyBounds(
      val left: Int,
      val top: Int,
      val right: Int,
      val bottom: Int
    )
  }
}
