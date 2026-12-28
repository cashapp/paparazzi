package app.cash.paparazzi.accessibility

import android.graphics.Rect
import app.cash.paparazzi.Paparazzi
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import java.awt.Color
import java.awt.image.BufferedImage

class AccessibilityFailureImageTest {
  @get:Rule
  val paparazzi = Paparazzi()

  @Test
  fun `highlights retain render coordinates and legend uses existing colors`() {
    val image = solidImage(Color.WHITE)
    val element = AccessibilityElement(
      id = "first",
      displayBounds = Rect(40, 80, 120, 160),
      semantics = AccessibilitySemantics(labels = listOf("First accessible element"))
    )
    val frame = AccessibilityFrame(listOf(element), width = 400, height = 600)

    val diagnostic = AccessibilityFailureImage.render(paparazzi.context, image, frame)

    assertThat(diagnostic.width).isAtLeast(image.width * 2)
    assertThat(diagnostic.height).isEqualTo(image.height)
    assertThat(diagnostic.getRGB(60, 100)).isNotEqualTo(Color.WHITE.rgb)
    assertThat(diagnostic.getRGB(10, 10)).isEqualTo(Color.WHITE.rgb)
    assertThat(diagnostic.getRGB(140, 180)).isEqualTo(Color.WHITE.rgb)
    assertThat(image.getRGB(60, 100)).isEqualTo(Color.WHITE.rgb)
    val legendPixels = diagnostic.getRGB(image.width, 0, image.width, image.height, null, 0, image.width)
    assertThat(legendPixels.any { it == Color.BLACK.rgb }).isTrue()
    assertThat(legendPixels.any { it != Color.WHITE.rgb && it != Color.BLACK.rgb }).isTrue()
  }

  @Test
  fun `empty hierarchy keeps main snapshot and includes empty legend`() {
    val image = solidImage(Color.BLUE)
    val diagnostic = AccessibilityFailureImage.render(
      paparazzi.context,
      image,
      AccessibilityFrame(emptyList(), width = 400, height = 600)
    )

    assertThat(diagnostic.getRGB(30, 30)).isEqualTo(Color.BLUE.rgb)
    assertThat(diagnostic.getRGB(image.width + 30, 30)).isEqualTo(Color.WHITE.rgb)
  }

  @Test
  fun `translucent highlights retain their color and alpha`() {
    val image = solidImage(Color(0, 0, 0, 0))
    val element = AccessibilityElement(
      id = "alpha",
      displayBounds = Rect(40, 80, 120, 160),
      semantics = AccessibilitySemantics(labels = listOf("Translucent highlight"))
    )

    val diagnostic = AccessibilityFailureImage.render(
      paparazzi.context,
      image,
      AccessibilityFrame(listOf(element), width = 400, height = 600)
    )

    assertThat(diagnostic.getRGB(60, 100)).isEqualTo(element.color.rgb)
    assertThat(diagnostic.getRGB(10, 10)).isEqualTo(0)
    assertThat(image.getRGB(60, 100)).isEqualTo(0)
  }

  @Test
  fun `24dp snapshot leaves room for legend text and all rows`() {
    val side = (24 * paparazzi.context.resources.displayMetrics.density).toInt()
    val image = solidImage(Color.WHITE, side, side)
    val icon = AccessibilityElement(
      id = "icon",
      displayBounds = Rect(0, 0, side, side),
      semantics = AccessibilitySemantics(labels = listOf("Icon"))
    )
    // Identical entries still occupy separate positions in the hierarchy.
    val elements = listOf(icon, icon, icon)

    val diagnostic = AccessibilityFailureImage.render(
      paparazzi.context,
      image,
      AccessibilityFrame(elements, width = side, height = side)
    )

    assertThat(diagnostic.width).isGreaterThan(image.width * 2)
    assertThat(diagnostic.height).isAtLeast(3 * side)
    val legendWidth = diagnostic.width - image.width
    val legendPixels = diagnostic.getRGB(image.width, 0, legendWidth, diagnostic.height, null, 0, legendWidth)
    assertThat(legendPixels.any { it == Color.BLACK.rgb }).isTrue()
    assertThat(legendPixels.any { it != Color.WHITE.rgb && it != Color.BLACK.rgb }).isTrue()
    // The last row must remain visible below the small snapshot's bottom edge.
    val bottomThird = legendPixels.takeLast(legendPixels.size / 3)
    assertThat(bottomThird.any { it == Color.BLACK.rgb }).isTrue()
    assertThat(image.getRGB(0, 0)).isEqualTo(Color.WHITE.rgb)
  }

  private fun solidImage(color: Color, width: Int = 400, height: Int = 600) =
    BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB).apply {
      val graphics = createGraphics()
      try {
        graphics.color = color
        graphics.fillRect(0, 0, width, height)
      } finally {
        graphics.dispose()
      }
    }
}
