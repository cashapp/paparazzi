package app.cash.paparazzi.sample

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.AndroidUiDispatcher
import androidx.compose.ui.unit.dp
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import org.junit.Assert.assertTrue
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runners.MethodSorters
import java.awt.image.BufferedImage
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.launch

/**
 * Compose's main dispatcher is shared by every test on the thread and holds all frame requests
 * behind the one it has queued. A frame request left in a test's render session must not starve
 * the next test of frames.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class ComposeFrameRequestAcrossTestsTest {
  @get:Rule
  val paparazzi = Paparazzi(
    deviceConfig = DeviceConfig.NEXUS_5.copy(screenWidth = 200, screenHeight = 200),
    snapshotHandler = CollectingHandler(mutableListOf<BufferedImage>())
  )

  @Test
  fun a_requestFrameAfterLastSnapshot() {
    paparazzi.snapshot { Box(Modifier.size(10.dp)) }
    @OptIn(kotlinx.coroutines.DelicateCoroutinesApi::class)
    GlobalScope.launch(AndroidUiDispatcher.Main, start = CoroutineStart.UNDISPATCHED) {
      withFrameNanos { }
    }
  }

  @Test
  fun b_nextTestStillGetsFrames() {
    var frames = 0
    paparazzi.gif(start = 0, end = 200, fps = 20) {
      LaunchedEffect(Unit) {
        while (true) withFrameNanos { frames++ }
      }
      Box(Modifier.size(10.dp))
    }
    assertTrue("Compose received $frames frames", frames > 0)
  }
}
