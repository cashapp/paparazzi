package app.cash.paparazzi.internal

import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.ui.platform.AndroidUiDispatcher
import kotlinx.coroutines.yield

/** Delivers the first Compose frame on the existing Handler pass so its effects can run before capture. */
internal class FirstFrameClock(
  private val startNanos: Long,
  private val beforeFirstCapture: () -> Boolean
) : MonotonicFrameClock {
  private val platformClock = AndroidUiDispatcher.CurrentThread[MonotonicFrameClock]!!
  private var awaitingFirstFrame = true

  override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R {
    if (awaitingFirstFrame) {
      awaitingFirstFrame = false
      if (beforeFirstCapture()) return awaitFirstFrame(onFrame)
    }
    return platformClock.withFrameNanos(onFrame)
  }

  private suspend fun <R> awaitFirstFrame(onFrame: (Long) -> R): R {
    yield()
    return if (beforeFirstCapture()) onFrame(startNanos) else platformClock.withFrameNanos(onFrame)
  }
}
