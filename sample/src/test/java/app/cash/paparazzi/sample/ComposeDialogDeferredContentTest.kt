package app.cash.paparazzi.sample

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import org.junit.Rule
import org.junit.Test

class ComposeDialogDeferredContentTest {
  @get:Rule
  val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5)

  @Test
  fun contentRevealedAfterPlacement() {
    paparazzi.snapshot {
      Dialog(onDismissRequest = {}) {
        var attached by remember { mutableStateOf(false) }
        DisposableEffect(Unit) {
          attached = true
          onDispose {}
        }
        if (attached) {
          var placed by remember { mutableStateOf(false) }
          Box(
            Modifier
              .size(100.dp)
              .onPlaced { placed = true }
              .alpha(if (placed) 1f else 0f)
              .background(Color.Red)
          )
        }
      }
    }
  }
}
