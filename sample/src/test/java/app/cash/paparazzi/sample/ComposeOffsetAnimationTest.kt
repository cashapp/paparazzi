package app.cash.paparazzi.sample

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.Density
import com.android.resources.ScreenOrientation
import org.junit.Rule
import org.junit.Test
import kotlinx.coroutines.delay

class ComposeOffsetAnimationTest {
  @get:Rule
  val paparazzi = Paparazzi(
    deviceConfig = DeviceConfig(
      screenWidth = 320,
      screenHeight = 120,
      xdpi = 160,
      ydpi = 160,
      density = Density.MEDIUM,
      orientation = ScreenOrientation.LANDSCAPE,
      softButtons = false
    ),
    useDeviceResolution = true
  )

  /** https://github.com/cashapp/paparazzi/issues/627 */
  @Test
  fun transitionAtOffsets() {
    for (offsetMillis in listOf(0L, 200L, 300L, 500L)) {
      paparazzi.snapshot(name = "${offsetMillis}ms", offsetMillis = offsetMillis) { DelayedExpand() }
    }
  }

  /** https://github.com/cashapp/paparazzi/issues/678 */
  @Test
  fun transitionGif() {
    paparazzi.gif(start = 0, end = 500, fps = 20) { DelayedExpand() }
  }
}

/** Expands a bar from 20dp to 280dp over 300ms, starting after a 100ms delay. */
@Composable
private fun DelayedExpand() {
  var expanded by remember { mutableStateOf(false) }
  LaunchedEffect(Unit) {
    delay(100)
    expanded = true
  }
  val transition = updateTransition(expanded, label = "expand")
  val width by transition.animateDp(
    transitionSpec = { tween(300, easing = LinearEasing) },
    label = "width"
  ) { if (it) 280.dp else 20.dp }

  Box(Modifier.fillMaxSize().background(Color.White).padding(16.dp)) {
    Box(Modifier.align(Alignment.TopStart).width(width).height(48.dp).background(Color(0xFF2C6BED)))
    Text("width = %.1f dp".format(width.value), Modifier.align(Alignment.BottomStart))
  }
}
