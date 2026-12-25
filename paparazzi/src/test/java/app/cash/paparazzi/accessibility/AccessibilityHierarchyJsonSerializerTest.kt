package app.cash.paparazzi.accessibility

import android.graphics.Rect
import app.cash.paparazzi.accessibility.AccessibilitySemantics.Action
import app.cash.paparazzi.accessibility.AccessibilitySemantics.Link
import app.cash.paparazzi.accessibility.AccessibilitySemantics.LiveRegion
import app.cash.paparazzi.accessibility.AccessibilitySemantics.Progress
import app.cash.paparazzi.accessibility.AccessibilitySemantics.ToggleState
import com.google.common.truth.Truth.assertThat
import com.squareup.moshi.Moshi
import org.junit.Test

class AccessibilityHierarchyJsonSerializerTest {
  private val serializer = AccessibilityHierarchyJsonSerializer()

  @Test
  fun `schema v1 preserves traversal order and render bounds`() {
    val first = AccessibilityElement(
      id = "first",
      displayBounds = Rect(-5, -7, 10, 10),
      semantics = AccessibilitySemantics(labels = listOf("First"))
    )
    val second = AccessibilityElement(
      id = "second",
      displayBounds = Rect(0, 10, 10, 20),
      semantics = AccessibilitySemantics(labels = listOf("Second"))
    )
    val hierarchy = serializer.toJson(AccessibilityFrame(listOf(first, second), width = 100, height = 200))

    assertThat(hierarchy).isEqualTo(
      """
      {
        "schemaVersion": 1,
        "frames": [
          {
            "renderWidth": 100,
            "renderHeight": 200,
            "imageWidth": 100,
            "imageHeight": 200,
            "elements": [
              {
                "bounds": {
                  "left": -5,
                  "top": -7,
                  "right": 10,
                  "bottom": 10
                },
                "semantics": {
                  "labels": [
                    "First"
                  ]
                }
              },
              {
                "bounds": {
                  "left": 0,
                  "top": 10,
                  "right": 10,
                  "bottom": 20
                },
                "semantics": {
                  "labels": [
                    "Second"
                  ]
                }
              }
            ]
          }
        ]
      }
      """.trimIndent()
    )
  }

  @Test
  fun `identical legends retain distinct labels and roles`() {
    val button = AccessibilityElement(
      id = "Pay, Button",
      displayBounds = Rect(),
      semantics = AccessibilitySemantics(labels = listOf("Pay"), role = "Button")
    )
    val literal = button.copy(semantics = AccessibilitySemantics(labels = listOf("Pay, Button")))

    assertThat(button.legendText).isEqualTo(literal.legendText)
    val entries = elements(listOf(button, literal))
    assertThat(entries[0]["semantics"]).isEqualTo(mapOf("labels" to listOf("Pay"), "role" to "Button"))
    assertThat(entries[1]["semantics"]).isEqualTo(mapOf("labels" to listOf("Pay, Button")))
  }

  @Test
  fun `unbounded progress omits non-finite values`() {
    val progress =
      Progress(indeterminate = false, current = 1f, min = Float.NEGATIVE_INFINITY, max = Float.POSITIVE_INFINITY)
    val element = AccessibilityElement("Progress", Rect(), semantics = AccessibilitySemantics(progress = progress))

    val semantics = elements(listOf(element)).single()["semantics"] as Map<*, *>
    assertThat(semantics["progress"]).isEqualTo(mapOf("indeterminate" to false, "current" to 1.0))
  }

  @Test
  fun `semantic values retain types and label boundaries`() {
    val element = AccessibilityElement(
      id = "",
      displayBounds = Rect(),
      semantics = AccessibilitySemantics(
        labels = listOf("Amount, total", "USD"),
        role = "Slider",
        stateDescription = "Pending",
        selected = false,
        toggleableState = ToggleState.INDETERMINATE,
        progress = Progress(indeterminate = false, current = 0.25f, min = -1f, max = 1f, steps = 4),
        editable = true,
        heading = true,
        error = "Required",
        liveRegionMode = LiveRegion.POLITE,
        inList = true,
        onClick = Action(label = null),
        setProgress = Action(label = "Adjust amount"),
        links = listOf(Link(Link.Type.URL, "Terms")),
        customActions = listOf("Clear, then close", "Reset")
      )
    )

    assertThat(elements(listOf(element)).single()["semantics"]).isEqualTo(
      mapOf(
        "labels" to listOf("Amount, total", "USD"),
        "role" to "Slider",
        "stateDescription" to "Pending",
        "selected" to false,
        "toggleableState" to "INDETERMINATE",
        "progress" to mapOf("indeterminate" to false, "current" to 0.25, "min" to -1.0, "max" to 1.0, "steps" to 4.0),
        "editable" to true,
        "heading" to true,
        "error" to "Required",
        "liveRegionMode" to "POLITE",
        "inList" to true,
        "onClick" to emptyMap<String, Any>(),
        "setProgress" to mapOf("label" to "Adjust amount"),
        "links" to listOf(mapOf("type" to "URL", "label" to "Terms")),
        "customActions" to listOf("Clear, then close", "Reset")
      )
    )
  }

  @Test
  fun `renaming a middle element only changes its own entry`() {
    val bounds = Rect(0, 0, 10, 10)
    val pay = AccessibilityElement("Pay", bounds, semantics = AccessibilitySemantics(labels = listOf("Pay")))
    val done = AccessibilityElement("Done", bounds, semantics = AccessibilitySemantics(labels = listOf("Done")))
    val send = AccessibilityElement("Send", bounds, semantics = AccessibilitySemantics(labels = listOf("Send")))
    val before = elements(listOf(pay, pay, done))
    val after = elements(listOf(pay, send, done))
    assertThat(after[0]).isEqualTo(before[0])
    assertThat(after[1]).isNotEqualTo(before[1])
    assertThat(after[2]).isEqualTo(before[2])
  }

  @Test
  fun `duplicate elements are retained in traversal order`() {
    val pay = AccessibilityElement("Pay", Rect(), semantics = AccessibilitySemantics(labels = listOf("Pay")))
    val done = AccessibilityElement("Done", Rect(), semantics = AccessibilitySemantics(labels = listOf("Done")))
    val order = listOf(pay, done, pay)
    val reordered = listOf(done, pay, pay)

    val entries = elements(order)
    assertThat(entries).hasSize(3)
    assertThat(entries[0]).isEqualTo(entries[2])
    assertThat(elements(reordered)).containsExactly(entries[1], entries[0], entries[2]).inOrder()
  }

  @Test
  fun `empty hierarchy retains canvas and image dimensions`() {
    val hierarchy = serializer.toJson(
      AccessibilityFrame(emptyList(), width = 1001, height = 2003, imageWidth = 500, imageHeight = 1000)
    )

    assertThat(hierarchy).isEqualTo(
      """
      {
        "schemaVersion": 1,
        "frames": [
          {
            "renderWidth": 1001,
            "renderHeight": 2003,
            "imageWidth": 500,
            "imageHeight": 1000,
            "elements": []
          }
        ]
      }
      """.trimIndent()
    )
  }

  private fun elements(orderedElements: List<AccessibilityElement>): List<Map<*, *>> {
    val hierarchy = serializer.toJson(AccessibilityFrame(orderedElements, width = 100, height = 200))
    val artifact = Moshi.Builder().build().adapter(Map::class.java).fromJson(hierarchy)!!
    val frame = (artifact["frames"] as List<*>).single() as Map<*, *>
    return (frame["elements"] as List<*>).map { it as Map<*, *> }
  }
}
