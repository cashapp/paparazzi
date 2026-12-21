package app.cash.paparazzi.accessibility

import android.graphics.Rect
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class AccessibilityElementCollectorTest {
  private val collector = AccessibilityElementCollector()

  @Test
  fun `withTraversalNeighbors assigns before and after ids`() {
    val first = AccessibilityElement(
      id = "first",
      displayBounds = Rect(),
      semantics = AccessibilitySemantics(labels = listOf("First"))
    )
    val second = AccessibilityElement(
      id = "second",
      displayBounds = Rect(),
      semantics = AccessibilitySemantics(labels = listOf("Second"))
    )
    val third = AccessibilityElement(
      id = "third",
      displayBounds = Rect(),
      semantics = AccessibilitySemantics(labels = listOf("Third"))
    )

    val withNeighbors = collector
      .withTraversalNeighbors(linkedSetOf(first, second, third))
      .toList()

    assertThat(withNeighbors.map { it.traversalId }).containsExactly("first", "second", "third").inOrder()
    assertThat(withNeighbors[0].beforeElementId).isNull()
    assertThat(withNeighbors[0].afterElementId).isEqualTo("second")
    assertThat(withNeighbors[1].beforeElementId).isEqualTo("first")
    assertThat(withNeighbors[1].afterElementId).isEqualTo("third")
    assertThat(withNeighbors[2].beforeElementId).isEqualTo("second")
    assertThat(withNeighbors[2].afterElementId).isNull()
  }

  @Test
  fun `duplicate labels get unique traversal ids and keep their original colors`() {
    val first = AccessibilityElement(
      id = "button",
      displayBounds = Rect(0, 0, 10, 10),
      semantics = AccessibilitySemantics(labels = listOf("OK"))
    )
    val second = AccessibilityElement(
      id = "button",
      displayBounds = Rect(0, 10, 10, 20),
      semantics = AccessibilitySemantics(labels = listOf("OK"))
    )

    val withNeighbors = collector
      .withTraversalNeighbors(listOf(first, second))
      .toList()

    assertThat(withNeighbors.map { it.traversalId }).containsExactly("button#1", "button#2").inOrder()
    assertThat(withNeighbors.map { it.id }).containsExactly("button", "button")
    assertThat(withNeighbors.map { it.legendText }).containsExactly("OK", "OK")
    assertThat(withNeighbors.map { it.color }).containsExactly(first.color, second.color)
    assertThat(withNeighbors[0].afterElementId).isEqualTo("button#2")
    assertThat(withNeighbors[1].beforeElementId).isEqualTo("button#1")
  }

  @Test
  fun `traversal ids skip existing suffixes`() {
    val first = AccessibilityElement(id = "button", displayBounds = Rect())
    val second = first.copy(displayBounds = Rect(0, 10, 10, 20))
    val third = first.copy(id = "button#1")

    val elements = collector.withTraversalNeighbors(listOf(first, second, third))

    assertThat(elements.map { it.traversalId }).containsExactly("button#2", "button#3", "button#1").inOrder()
  }
}
