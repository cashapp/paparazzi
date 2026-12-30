package app.cash.paparazzi.sample

import android.animation.ValueAnimator
import android.view.animation.LinearInterpolator
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import app.cash.paparazzi.Snapshot
import app.cash.paparazzi.SnapshotHandler
import com.android.resources.Density
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.awt.image.BufferedImage
import kotlinx.coroutines.delay

/**
 * An offset snapshot must render what the gif renders at the same time, whichever snapshot ran
 * before it.
 */
class ComposeOffsetFrameTimingTest {
  private val frames = mutableListOf<BufferedImage>()

  @get:Rule
  val paparazzi = Paparazzi(
    deviceConfig = DeviceConfig(
      screenWidth = 240,
      screenHeight = 120,
      xdpi = 160,
      ydpi = 160,
      density = Density.MEDIUM,
      softButtons = false
    ),
    useDeviceResolution = true,
    snapshotHandler = CollectingHandler(frames)
  )

  @Test
  fun offsetSnapshotsMatchGifFrames() {
    paparazzi.gif(start = 0, end = 500, fps = 20) { Animations() }
    val gif = frames.toList()
    frames.clear()

    for (offsetMillis in listOf(50L, 100L, 150L, 200L, 300L, 500L)) {
      paparazzi.snapshot(offsetMillis = offsetMillis) { Animations() }
      assertSameImage("${offsetMillis}ms", gif[(offsetMillis / 50).toInt()], frames.removeAt(0))
    }
  }

  @Test
  fun offsetSnapshotsMatchAfterALongerSnapshot() {
    paparazzi.gif(start = 0, end = 300, fps = 20) { Animations() }
    val gif = frames.toList()
    frames.clear()

    for (offsetMillis in listOf(100L, 200L, 300L)) {
      // The clock rewinds from 600ms for every snapshot.
      paparazzi.snapshot(offsetMillis = 600L) { Animations() }
      paparazzi.snapshot(offsetMillis = offsetMillis) { Animations() }
      assertSameImage("${offsetMillis}ms", gif[(offsetMillis / 50).toInt()], frames.last())
    }
  }

  @Test
  fun renderThreadRippleMatchesGifFrames() {
    paparazzi.gif(start = 0, end = 400, fps = 20) { PressedRipple() }
    val gif = frames.toList()
    frames.clear()

    for (offsetMillis in listOf(150L, 250L, 400L)) {
      paparazzi.snapshot(offsetMillis = offsetMillis) { PressedRipple() }
      assertSameImage("${offsetMillis}ms", gif[(offsetMillis / 50).toInt()], frames.removeAt(0))
    }
  }

  private fun assertSameImage(label: String, expected: BufferedImage, actual: BufferedImage) {
    var differing = 0
    for (x in 0 until expected.width) {
      for (y in 0 until expected.height) {
        if (expected.getRGB(x, y) != actual.getRGB(x, y)) differing++
      }
    }
    assertTrue("$label: $differing pixels differ from the gif frame", differing == 0)
  }
}

/** A Compose animation, one started after a coroutine delay, and a View animator, as bars. */
@Composable
private fun Animations() {
  val linear = remember { Animatable(0f) }
  LaunchedEffect(Unit) { linear.animateTo(1f, tween(500, easing = LinearEasing)) }

  var expanded by remember { mutableStateOf(false) }
  LaunchedEffect(Unit) {
    delay(150)
    expanded = true
  }
  val delayed by updateTransition(expanded, label = "delayed").animateDp(
    transitionSpec = { tween(300, easing = LinearEasing) },
    label = "width"
  ) { if (it) 200.dp else 0.dp }

  var animated by remember { mutableFloatStateOf(0f) }
  DisposableEffect(Unit) {
    val animator = ValueAnimator.ofFloat(0f, 1f).apply {
      duration = 500L
      interpolator = LinearInterpolator()
      addUpdateListener { animated = it.animatedValue as Float }
      start()
    }
    onDispose { animator.cancel() }
  }

  Column(Modifier.fillMaxSize().background(Color.White)) {
    Box(Modifier.height(20.dp).width(200.dp * linear.value).background(Color.Blue))
    Box(Modifier.height(20.dp).width(delayed).background(Color.Red))
    Box(Modifier.height(20.dp).width(200.dp * animated).background(Color.Green))
  }
}

/** A ripple pressed at 100ms, which animates on the render thread. */
@Composable
private fun PressedRipple() {
  val interactions = remember { MutableInteractionSource() }
  Box(
    Modifier
      .size(100.dp)
      .background(Color.Black)
      .clickable(interactions, indication = ripple(color = Color.White), onClick = {})
  )
  LaunchedEffect(Unit) {
    delay(100L)
    val press = PressInteraction.Press(Offset(50f, 50f))
    interactions.emit(press)
    delay(150L)
    interactions.emit(PressInteraction.Release(press))
  }
}

internal class CollectingHandler(private val frames: MutableList<BufferedImage>) : SnapshotHandler {
  override fun newFrameHandler(snapshot: Snapshot, frameCount: Int, fps: Int) =
    object : SnapshotHandler.FrameHandler {
      override fun handle(image: BufferedImage) {
        frames += image
      }

      override fun close() = Unit
    }

  override fun close() = Unit
}
