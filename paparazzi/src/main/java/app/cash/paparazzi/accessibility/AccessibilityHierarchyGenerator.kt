package app.cash.paparazzi.accessibility

import android.view.View

internal class AccessibilityHierarchyGenerator(
  private val collector: AccessibilityElementCollector = AccessibilityElementCollector()
) {
  fun generate(windowRoots: List<View>, width: Int, height: Int): AccessibilityFrame {
    return AccessibilityFrame(
      elements = collector.collect(windowRoots),
      width = width,
      height = height
    )
  }
}
