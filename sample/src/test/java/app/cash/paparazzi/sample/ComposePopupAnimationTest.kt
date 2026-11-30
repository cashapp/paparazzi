package app.cash.paparazzi.sample

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import app.cash.paparazzi.Paparazzi
import app.cash.paparazzi.Snapshot
import app.cash.paparazzi.SnapshotHandler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.awt.image.BufferedImage
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay

class ComposePopupAnimationTest {
  private val frames = CapturingFrames()

  @get:Rule
  val paparazzi = Paparazzi(snapshotHandler = frames)

  @Test
  fun counterUpdatesInsidePopup() {
    paparazzi.gif(end = 2000, fps = 30) {
      Box(Modifier.fillMaxSize().background(Color.White)) {
        // Popup content lives in a separate window and must keep updating in captured frames.
        Popup(alignment = Alignment.Center) {
          val count by produceState(initialValue = 0) {
            while (true) {
              delay(200.milliseconds)
              value += 1
            }
          }

          Box(
            modifier = Modifier.size(96.dp).background(Color.LightGray),
            contentAlignment = Alignment.Center
          ) {
            BasicText(
              text = count.toString(),
              style = TextStyle(color = Color.Blue, fontSize = 32.sp)
            )
          }
        }
      }
    }

    assertEquals(61, frames.count)
    // Handler callbacks can shift a counter update by one frame. Check rendered changes rather
    // than requiring each tick to land on the exact same frame in an animation golden.
    assertTrue(
      "Expected at least ten distinct counter images, captured ${frames.hashes.size}",
      frames.hashes.size >= 10
    )
  }

  private class CapturingFrames : SnapshotHandler {
    var count = 0
    val hashes = mutableSetOf<Int>()

    override fun newFrameHandler(snapshot: Snapshot, frameCount: Int, fps: Int): SnapshotHandler.FrameHandler =
      object : SnapshotHandler.FrameHandler {
        override fun handle(image: BufferedImage) {
          count++
          hashes += image.getRGB(0, 0, image.width, image.height, null, 0, image.width).contentHashCode()
        }

        override fun close() = Unit
      }

    override fun close() = Unit
  }
}
