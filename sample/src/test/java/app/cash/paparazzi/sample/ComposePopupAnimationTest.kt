package app.cash.paparazzi.sample

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import app.cash.paparazzi.Paparazzi
import org.junit.Rule
import org.junit.Test

class ComposePopupAnimationTest {
  @get:Rule
  val paparazzi = Paparazzi()

  @Test
  fun counterUpdatesInsidePopup() {
    paparazzi.gif(end = 2000, fps = 30) {
      Box(Modifier.fillMaxSize().background(Color.White)) {
        // Popup content lives in a separate window and must keep updating in captured frames.
        Popup(alignment = Alignment.Center) {
          val count by produceState(initialValue = 0) {
            // Tie counter transitions to the same clock that drives the captured animation.
            while (true) {
              withFrameMillis { frameTime ->
                value = (frameTime / 200).toInt()
              }
            }
          }

          Box(
            modifier = Modifier.size(96.dp).background(Color.LightGray),
            contentAlignment = Alignment.Center
          ) {
            BasicText(
              text = count.toString(),
              style = TextStyle(color = Color.Blue, fontSize = 32.sp)
            )
          }
        }
      }
    }
  }
}
