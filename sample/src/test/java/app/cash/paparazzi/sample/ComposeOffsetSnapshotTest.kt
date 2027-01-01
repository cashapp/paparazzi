package app.cash.paparazzi.sample

import android.animation.ValueAnimator
import android.view.animation.LinearInterpolator
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import app.cash.paparazzi.Snapshot
import app.cash.paparazzi.SnapshotHandler
import com.android.resources.Density
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.awt.image.BufferedImage
import kotlinx.coroutines.delay

/**
 * An offset snapshot shows content as it looks that long after it was first shown.
 * https://github.com/cashapp/paparazzi/issues/627, https://github.com/cashapp/paparazzi/issues/678
 */
class ComposeOffsetSnapshotTest {
  private val handler = CollectingHandler()

  @get:Rule
  val paparazzi = offsetPaparazzi(handler)

  @Test
  fun tween() = assertBarWidths(expectedStartMillis = 0L) { TweenBar() }

  @Test
  fun transition() = assertBarWidths(expectedStartMillis = 0L) { TransitionBar() }

  @Test
  fun tweenAfterDelay() = assertBarWidths(expectedStartMillis = 200L) { DelayedTweenBar() }

  /**
   * The target changes after the delay, and the transition's frame loop is launched by the frame
   * that recomposes it, so it gets its first frame one 60 Hz frame later, as on a device.
   */
  @Test
  fun transitionAfterDelay() = assertBarWidths(expectedStartMillis = 217L, tolerancePx = 1) { DelayedTransitionBar() }

  @Test
  fun valueAnimatorStartedInComposition() = assertBarWidths(expectedStartMillis = 0L) { ValueAnimatorBar() }

  @Test
  fun clockRewindsBetweenSnapshots() {
    for (offsetMillis in listOf(800L, 300L, 0L, 500L, 300L)) {
      paparazzi.snapshot(offsetMillis = offsetMillis) { DelayedTweenBar() }
      assertEquals("${offsetMillis}ms", expectedWidth(offsetMillis, startMillis = 200L), barWidth(handler.last()))
    }
  }

  private fun assertBarWidths(expectedStartMillis: Long, tolerancePx: Int = 0, content: @Composable () -> Unit) {
    for (offsetMillis in listOf(0L, 100L, 300L, 500L, 1_000L)) {
      paparazzi.snapshot(offsetMillis = offsetMillis, composable = content)
      assertEquals(
        "${offsetMillis}ms",
        expectedWidth(offsetMillis, expectedStartMillis).toFloat(),
        barWidth(handler.last()).toFloat(),
        tolerancePx.toFloat()
      )
    }
  }

  /** A linear 1s animation from 0 to [BAR_MAX] px that starts at [startMillis]. */
  private fun expectedWidth(offsetMillis: Long, startMillis: Long): Int =
    (BAR_MAX * ((offsetMillis - startMillis) / 1_000f).coerceIn(0f, 1f)).toInt()
}

internal fun offsetPaparazzi(handler: CollectingHandler) =
  Paparazzi(
    deviceConfig = DeviceConfig(
      screenWidth = 220,
      screenHeight = 220,
      xdpi = 160,
      ydpi = 160,
      density = Density.MEDIUM,
      softButtons = false
    ),
    snapshotHandler = handler,
    useDeviceResolution = true
  )

/** Collects frames in memory instead of writing goldens. */
internal class CollectingHandler : SnapshotHandler {
  val frames = mutableListOf<BufferedImage>()

  fun last(): BufferedImage = frames.last()

  override fun newFrameHandler(snapshot: Snapshot, frameCount: Int, fps: Int) =
    object : SnapshotHandler.FrameHandler {
      override fun handle(image: BufferedImage) {
        frames += image
      }

      override fun close() = Unit
    }

  override fun close() = Unit
}

internal const val BAR_MAX = 200

/** The width of the black bar, in px. */
internal fun barWidth(image: BufferedImage): Int =
  (0 until image.width).count { x -> image.getRGB(x, 10) and 0xff < 128 }

@Composable
internal fun Bar(fraction: Float) {
  Box(Modifier.fillMaxSize().background(Color.White)) {
    Box(
      Modifier.padding(top = 5.dp)
        .size(width = (BAR_MAX * fraction.coerceIn(0f, 1f)).dp, height = 10.dp)
        .background(Color.Black)
    )
  }
}

@Composable
internal fun TweenBar() {
  val fraction = remember { Animatable(0f) }
  LaunchedEffect(Unit) { fraction.animateTo(1f, tween(1_000, easing = LinearEasing)) }
  Bar(fraction.value)
}

@Composable
private fun TransitionBar() {
  val state = remember { MutableTransitionState(false).apply { targetState = true } }
  val fraction by rememberTransition(state, label = "bar").animateFloat(
    transitionSpec = { tween(1_000, easing = LinearEasing) },
    label = "fraction"
  ) { if (it) 1f else 0f }
  Bar(fraction)
}

@Composable
internal fun DelayedTweenBar() {
  val fraction = remember { Animatable(0f) }
  LaunchedEffect(Unit) {
    delay(200)
    fraction.animateTo(1f, tween(1_000, easing = LinearEasing))
  }
  Bar(fraction.value)
}

@Composable
private fun DelayedTransitionBar() {
  var target by remember { mutableStateOf(false) }
  LaunchedEffect(Unit) {
    delay(200)
    target = true
  }
  val fraction by updateTransition(target, label = "bar").animateFloat(
    transitionSpec = { tween(1_000, easing = LinearEasing) },
    label = "fraction"
  ) { if (it) 1f else 0f }
  Bar(fraction)
}

@Composable
private fun ValueAnimatorBar() {
  var fraction by remember { mutableFloatStateOf(0f) }
  DisposableEffect(Unit) {
    val animator = ValueAnimator.ofFloat(0f, 1f).apply {
      duration = 1_000
      interpolator = LinearInterpolator()
      addUpdateListener { fraction = it.animatedValue as Float }
      start()
    }
    onDispose { animator.cancel() }
  }
  Bar(fraction)
}
