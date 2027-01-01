package app.cash.paparazzi.sample

import android.animation.ValueAnimator
import android.view.animation.LinearInterpolator
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.Text
import androidx.compose.material.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.Density
import com.android.resources.ScreenOrientation
import org.junit.Rule
import org.junit.Test
import kotlinx.coroutines.delay

/**
 * Goldens of animation state at snapshot offsets and in gifs. Each row prints its value next to
 * the value expected after the time shown at the top, which Compose's frame clock measured from
 * the first frame, so every image shows whether the rendered state is right.
 */
class ComposeAnimationStateTest {
  @get:Rule
  val paparazzi = Paparazzi(
    deviceConfig = DeviceConfig(
      screenWidth = 520,
      screenHeight = 200,
      xdpi = 160,
      ydpi = 160,
      density = Density.MEDIUM,
      orientation = ScreenOrientation.LANDSCAPE,
      softButtons = false
    ),
    useDeviceResolution = true
  )

  @Test
  fun offsets() {
    for (offsetMillis in listOf(0L, 100L, 250L, 500L, 1_000L, 1_500L)) {
      paparazzi.snapshot(name = "${offsetMillis}ms", offsetMillis = offsetMillis) { AnimationStates() }
    }
  }

  @Test
  fun gif() {
    paparazzi.gif(start = 0L, end = 1_500L, fps = 10) { AnimationStates() }
  }

  @Test
  fun gifFromOffset() {
    paparazzi.gif(start = 500L, end = 1_000L, fps = 10) { AnimationStates() }
  }

  @Test
  fun rippleOffsets() {
    for (offsetMillis in listOf(200L, 300L, 450L, 700L)) {
      paparazzi.snapshot(name = "${offsetMillis}ms", offsetMillis = offsetMillis) { PressedRippleState() }
    }
  }

  @Test
  fun rippleGif() {
    paparazzi.gif(start = 0L, end = 700L, fps = 20) { PressedRippleState() }
  }
}

/** Every animation runs for 1s linearly; the delayed ones start 300ms in. */
private const val DURATION_MILLIS = 1_000
private const val DELAY_MILLIS = 300L

@Composable
private fun AnimationStates() {
  val elapsedMillis = rememberElapsedMillis()

  val tween = remember { Animatable(0f) }
  LaunchedEffect(Unit) { tween.animateTo(1f, tween(DURATION_MILLIS, easing = LinearEasing)) }

  val transitionState = remember { MutableTransitionState(false).apply { targetState = true } }
  val transition by rememberTransition(transitionState, label = "transition").animateFloat(
    transitionSpec = { tween(DURATION_MILLIS, easing = LinearEasing) },
    label = "fraction"
  ) { if (it) 1f else 0f }

  val delayed = remember { Animatable(0f) }
  LaunchedEffect(Unit) {
    delay(DELAY_MILLIS)
    delayed.animateTo(1f, tween(DURATION_MILLIS, easing = LinearEasing))
  }

  var animator by remember { mutableFloatStateOf(0f) }
  DisposableEffect(Unit) {
    val valueAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
      duration = DURATION_MILLIS.toLong()
      interpolator = LinearInterpolator()
      addUpdateListener { animator = it.animatedValue as Float }
      start()
    }
    onDispose { valueAnimator.cancel() }
  }

  Column(Modifier.fillMaxSize().background(Color.White).padding(8.dp)) {
    Text("t = $elapsedMillis ms", fontSize = 14.sp)
    Spacer(Modifier.height(6.dp))
    StateRow("tween", tween.value, expected(elapsedMillis))
    StateRow("transition", transition, expected(elapsedMillis))
    StateRow("delay+tween", delayed.value, expected(elapsedMillis - DELAY_MILLIS))
    StateRow("ValueAnimator", animator, expected(elapsedMillis))
  }
}

private fun expected(elapsedMillis: Long): Float = (elapsedMillis / DURATION_MILLIS.toFloat()).coerceIn(0f, 1f)

@Composable
private fun StateRow(label: String, actual: Float, expected: Float) {
  Row(Modifier.height(28.dp), verticalAlignment = Alignment.CenterVertically) {
    Text(label, Modifier.width(96.dp), fontSize = 12.sp)
    Box(Modifier.size(width = 200.dp, height = 16.dp).background(Color(0xFFE2E8F0))) {
      Box(Modifier.size(width = 200.dp * actual, height = 16.dp).background(Color(0xFF2C6BED)))
    }
    Text(
      "${percent(actual)} (expected ${percent(expected)})",
      Modifier.padding(start = 8.dp),
      fontSize = 11.sp
    )
  }
}

private fun percent(fraction: Float) = "%.0f%%".format(fraction * 100)

/** Milliseconds since the content's first frame, read from Compose's frame clock. */
@Composable
private fun rememberElapsedMillis(): Long {
  var elapsedMillis by remember { mutableLongStateOf(0L) }
  LaunchedEffect(Unit) {
    val startNanos = withFrameNanos { it }
    while (true) {
      withFrameNanos { elapsedMillis = (it - startNanos) / 1_000_000 }
    }
  }
  return elapsedMillis
}

/** A ripple pressed 200ms in and released 150ms later. */
@Composable
private fun PressedRippleState() {
  val elapsedMillis = rememberElapsedMillis()
  val interactions = remember { MutableInteractionSource() }
  LaunchedEffect(Unit) {
    delay(200)
    val press = PressInteraction.Press(Offset(100f, 60f))
    interactions.emit(press)
    delay(150)
    interactions.emit(PressInteraction.Release(press))
  }
  Column(Modifier.fillMaxSize().background(Color.White).padding(8.dp)) {
    Text("t = $elapsedMillis ms (pressed 200 to 350 ms)", fontSize = 14.sp)
    Spacer(Modifier.height(6.dp))
    Box(
      Modifier
        .size(200.dp, 120.dp)
        .background(Color.Black)
        .clickable(interactions, indication = ripple(color = Color.White), onClick = {})
    )
  }
}
