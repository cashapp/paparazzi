package app.cash.paparazzi.sample

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.unit.dp
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import org.junit.Rule
import org.junit.Test

class ComposeScreenPositionTest {
  @get:Rule
  val paparazzi = Paparazzi(
    deviceConfig = DeviceConfig.NEXUS_5.copy(screenWidth = 480, screenHeight = 480)
  )

  @Test
  fun screenPositionOnFirstFrame() {
    paparazzi.snapshot {
      var position by remember { mutableStateOf(Offset.Unspecified) }
      Box(Modifier.fillMaxSize().background(Color.White), contentAlignment = Alignment.Center) {
        // Read the screen position before any animation has advanced the clock.
        Box(
          Modifier.size(104.dp, 44.dp)
            .onGloballyPositioned { position = it.positionOnScreen() }
            .background(Color(0xffadced9)),
          contentAlignment = Alignment.Center
        ) {
          Text("Settings")
        }
        Text(position.toString(), Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp))
      }
    }
  }
}
