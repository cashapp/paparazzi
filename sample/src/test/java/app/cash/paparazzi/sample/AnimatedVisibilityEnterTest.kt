package app.cash.paparazzi.sample

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import app.cash.paparazzi.Snapshot
import app.cash.paparazzi.SnapshotHandler
import com.android.resources.Density
import com.android.resources.ScreenOrientation
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.awt.image.BufferedImage

/**
 * Content that enters with an animation as soon as it's shown. The enter animations only register
 * once the content is measured, so they're lost if the first animation frame comes before that.
 */
class AnimatedVisibilityEnterTest {
  private val frames = mutableListOf<BufferedImage>()

  @get:Rule
  val paparazzi = Paparazzi(
    deviceConfig = DeviceConfig(
      screenWidth = 220,
      screenHeight = 60,
      xdpi = 160,
      ydpi = 160,
      density = Density.MEDIUM,
      orientation = ScreenOrientation.LANDSCAPE,
      softButtons = false
    ),
    useDeviceResolution = true,
    snapshotHandler = object : SnapshotHandler {
      override fun newFrameHandler(snapshot: Snapshot, frameCount: Int, fps: Int) =
        object : SnapshotHandler.FrameHandler {
          override fun handle(image: BufferedImage) {
            frames += image
          }

          override fun close() = Unit
        }

      override fun close() = Unit
    }
  )

  @Test
  fun enterAnimationsPlayFromFirstFrame() {
    paparazzi.gif(start = 0L, end = 1_000L, fps = 4) { EnteringContent() }

    // The fade's blue channel stays 0xff; red and green fall from white as the alpha rises.
    assertEquals(listOf(0xff, 0xbf, 0x7f, 0x3f, 0x00), frames.map { it.getRGB(100, 10) shr 16 and 0xff })
    assertEquals(
      listOf(0, 50, 100, 150, 200),
      frames.map { frame ->
        (0 until frame.width).count {
          frame.getRGB(it, 30) and
            0xffffff ==
            0x0000ff
        }
      }
    )
  }
}

@Composable
private fun EnteringContent() {
  Column(Modifier.fillMaxSize().background(Color.White)) {
    EnteringRow(fadeIn(tween(1_000, easing = LinearEasing)))
    EnteringRow(expandHorizontally(tween(1_000, easing = LinearEasing)))
  }
}

@Composable
private fun EnteringRow(enter: EnterTransition) {
  val visible = remember { MutableTransitionState(false).apply { targetState = true } }
  Box(Modifier.height(20.dp)) {
    AnimatedVisibility(visible, enter = enter) {
      Box(Modifier.size(200.dp, 20.dp).background(Color.Blue))
    }
  }
}
