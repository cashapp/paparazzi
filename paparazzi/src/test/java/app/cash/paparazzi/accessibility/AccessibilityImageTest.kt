package app.cash.paparazzi.accessibility

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.awt.Color
import java.awt.Rectangle
import java.awt.image.BufferedImage

class AccessibilityImageTest {
  @Test
  fun annotatesACopyAtRenderResolutionAndPreservesRepeatedRows() {
    val input = BufferedImage(160, 80, BufferedImage.TYPE_INT_ARGB)
    input.setRGB(20, 20, Color.WHITE.rgb)
    val label = Highlight(10, 10, 40, 40, Color(255, 0, 0, 40).rgb, "Pay, Button")

    val image = AccessibilityImage.render(input, listOf(HighlightLayer(listOf(label, label))), density = 1f)

    assertThat(image.width).isEqualTo(320)
    assertThat(image.height).isEqualTo(80)
    assertThat(input.getRGB(20, 20)).isEqualTo(Color.WHITE.rgb)
    assertThat(image.getRGB(20, 20)).isNotEqualTo(input.getRGB(20, 20))
    assertThat(image.getRGB(60, 60)).isEqualTo(0)
    assertThat(image.getRGB(176, 12)).isEqualTo(Color(255, 215, 215).rgb)
    assertThat(image.getRGB(176, 36)).isEqualTo(image.getRGB(176, 12))
    val words = image.getRGB(188, 4, 120, 17, null, 0, 120)
    assertThat(words.any { it != Color.WHITE.rgb }).isTrue()
    assertThat(image.getRGB(188, 28, 120, 17, null, 0, 120)).isEqualTo(words)
  }

  @Test
  fun wrappedLabelMovesTheNextBadgeBelowItsLastLine() {
    val input = BufferedImage(80, 140, BufferedImage.TYPE_INT_ARGB)
    val long = Highlight(0, 0, 20, 10, Color(255, 0, 0, 40).rgb, "Pay now Pay now Pay now Pay now")
    val next = long.copy(text = "Done", color = Color(0, 255, 0, 40).rgb)

    val image = AccessibilityImage.render(input, listOf(HighlightLayer(listOf(long, next))), density = 1f)

    // The second badge would start at y=28 if the first label occupied a single row.
    assertThat(image.getRGB(96, 36)).isEqualTo(Color.WHITE.rgb)
    val badgeColumn = image.getRGB(96, 44, 1, 96, null, 0, 1)
    assertThat(badgeColumn).asList().contains(Color(215, 255, 215).rgb)
  }

  @Test
  fun dimAndOcclusionApplyOnlyToHighlightsBehindTheWindow() {
    val input = BufferedImage(160, 80, BufferedImage.TYPE_INT_ARGB)
    val graphics = input.createGraphics()
    graphics.color = Color(19, 19, 19)
    graphics.fillRect(0, 0, 160, 80)
    graphics.color = Color.WHITE
    graphics.fillRect(60, 10, 80, 60)
    graphics.dispose()

    val dialog = HighlightLayer(
      highlights = listOf(Highlight(70, 20, 100, 60, Color(0, 255, 0, 40).rgb, "Dialog")),
      cover = Rectangle(60, 10, 80, 60),
      dim = Color(0, 0, 0, 153)
    )
    val app = HighlightLayer(listOf(Highlight(10, 10, 150, 70, Color(255, 255, 0, 40).rgb, "App")))
    val image = AccessibilityImage.render(input, listOf(dialog, app), density = 1f)

    // An already dimmed pixel outside the highlight, the dimmed fill, and the uncovered dialog.
    assertThat(image.getRGB(2, 20)).isEqualTo(input.getRGB(2, 20))
    assertThat(image.getRGB(20, 20)).isEqualTo(Color(32, 32, 16).rgb)
    assertThat(image.getRGB(120, 30)).isEqualTo(Color.WHITE.rgb)
    assertThat(image.getRGB(80, 30)).isEqualTo(Color(215, 255, 215).rgb)
    // Legend badges retain their original colors and front-to-back ordering.
    assertThat(image.getRGB(176, 12)).isEqualTo(Color(215, 255, 215).rgb)
    assertThat(image.getRGB(176, 36)).isEqualTo(Color(255, 255, 215).rgb)
  }

  @Test
  fun unlabeledWindowStillCoversLowerLayers() {
    val input = BufferedImage(100, 60, BufferedImage.TYPE_INT_ARGB)
    val dialog = HighlightLayer(emptyList(), cover = Rectangle(30, 10, 40, 40))
    val app = HighlightLayer(listOf(Highlight(0, 0, 100, 60, Color(255, 0, 0, 40).rgb, "App")))

    val output = AccessibilityImage.render(input, listOf(dialog, app), density = 1f)

    assertThat(output.getRGB(50, 30)).isEqualTo(0)
    assertThat(output.getRGB(10, 30)).isEqualTo(Color(255, 0, 0, 40).rgb)
  }
}
