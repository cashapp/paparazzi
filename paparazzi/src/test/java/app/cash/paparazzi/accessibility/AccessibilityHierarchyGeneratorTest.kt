package app.cash.paparazzi.accessibility

import android.widget.TextView
import app.cash.paparazzi.Paparazzi
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test

class AccessibilityHierarchyGeneratorTest {
  @get:Rule
  val paparazzi = Paparazzi()

  @Test
  fun `generate returns one structured frame from ordered window roots`() {
    val windowRoots = listOf(
      TextView(paparazzi.context).apply { text = "First window" },
      TextView(paparazzi.context).apply { text = "Second window" }
    )

    val frame = AccessibilityHierarchyGenerator().generate(
      windowRoots = windowRoots,
      width = 100,
      height = 200
    )

    assertThat(frame.elements.flatMap { it.semantics.labels.orEmpty() })
      .containsExactly("First window", "Second window")
      .inOrder()
    assertThat(frame.width).isEqualTo(100)
    assertThat(frame.height).isEqualTo(200)
  }
}
