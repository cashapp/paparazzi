package app.cash.paparazzi.accessibility

import app.cash.paparazzi.internal.PaparazziJson
import com.squareup.moshi.JsonAdapter

internal class AccessibilityHierarchyJsonSerializer {
  fun toJson(frame: AccessibilityFrame): String {
    val jsonFrame = AccessibilityHierarchyJsonFrame(
      renderWidth = frame.width,
      renderHeight = frame.height,
      imageWidth = frame.imageWidth,
      imageHeight = frame.imageHeight,
      elements = frame.elements.map { it.toHierarchyJsonElement() }
    )
    return hierarchyJsonAdapter.toJson(AccessibilityHierarchy(schemaVersion = 1, frames = listOf(jsonFrame)))
  }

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
    private val hierarchyJsonAdapter: JsonAdapter<AccessibilityHierarchy> =
      PaparazziJson.moshi
        .adapter(AccessibilityHierarchy::class.java)
        .indent("  ")

    data class AccessibilityHierarchy(
      val schemaVersion: Int,
      val frames: List<AccessibilityHierarchyJsonFrame>
    )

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
