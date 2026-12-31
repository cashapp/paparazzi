package app.cash.paparazzi.sample

import androidx.compose.material.CircularProgressIndicator
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import org.junit.Assert.assertEquals
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runners.MethodSorters

/**
 * Compose's main dispatcher is shared by every test on the thread. Work it queued in one test's
 * render session must not stop the next test's Compose content from getting frames.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class ComposeFramesAcrossTestsTest {
  private val handler = CollectingHandler()

  @get:Rule
  val paparazzi = offsetPaparazzi(handler)

  @Test
  fun a_writeStateAfterLastSnapshot() {
    paparazzi.snapshot(offsetMillis = 200L) { CircularProgressIndicator() }
    mutableStateOf(0).value = 1
    Snapshot.sendApplyNotifications()
  }

  @Test
  fun b_nextTestAnimates() {
    paparazzi.gif(start = 0L, end = 300L, fps = 10) { TweenBar() }
    assertEquals(listOf(0, 20, 40, 60), handler.frames.map(::barWidth))

    paparazzi.snapshot(offsetMillis = 300L) { DelayedTweenBar() }
    assertEquals(20, barWidth(handler.last()))
  }
}
