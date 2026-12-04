package app.cash.paparazzi.plugin.test

import android.os.Handler
import android.os.Looper
import android.view.Choreographer
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.ComposeView
import app.cash.paparazzi.PaparazziSdk
import org.junit.Assert.assertEquals
import org.junit.Test

class ComposeFrameDispatchTest {
  @Test
  fun handlerPostedDuringFrameRunsAfterCapture() {
    val events = mutableListOf<String>()
    val sdk = PaparazziSdk { events += "capture" }
    sdk.setup()
    sdk.prepare()
    try {
      val handler = Handler(Looper.getMainLooper())
      val view = ComposeView(sdk.context)
      view.setContent {
        LaunchedEffect(Unit) {
          Choreographer.getInstance().postFrameCallback {
            events += "frame"
            handler.postAtTime({ events += "handler" }, 0L)
          }
        }
      }
      sdk.gif(view, end = 20L, fps = 50)
    } finally {
      sdk.teardown()
    }

    assertEquals(listOf("frame", "capture", "handler", "capture"), events)
  }
}
