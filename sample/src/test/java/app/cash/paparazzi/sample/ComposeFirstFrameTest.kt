package app.cash.paparazzi.sample

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.unit.dp
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import org.junit.Rule
import org.junit.Test

class ComposeFirstFrameTest {
  @get:Rule
  val paparazzi = Paparazzi(
    deviceConfig = DeviceConfig.NEXUS_5.copy(screenWidth = 480, screenHeight = 480),
    theme = "android:Theme.Material.Light.NoActionBar"
  )

  @Test
  fun screenPosition() {
    paparazzi.snapshot {
      var position by remember { mutableStateOf(Offset.Unspecified) }
      Text(
        position.toString(),
        Modifier.padding(8.dp).onGloballyPositioned { position = it.positionOnScreen() }
      )
    }
  }

  @Test
  fun instantFadeAfterMeasure() {
    paparazzi.snapshot {
      var measured by remember { mutableStateOf(false) }
      Box(Modifier.padding(8.dp).onSizeChanged { measured = true }) {
        AnimatedVisibility(visible = measured, enter = fadeIn(snap())) {
          Text("Visible")
        }
      }
    }
  }
}
