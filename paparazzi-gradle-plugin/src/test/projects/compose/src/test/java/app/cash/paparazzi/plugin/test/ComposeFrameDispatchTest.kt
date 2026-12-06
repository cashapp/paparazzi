package app.cash.paparazzi.plugin.test

import android.app.Dialog
import android.os.Handler
import android.os.Looper
import android.view.Choreographer
import android.widget.FrameLayout
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.ComposeView
import app.cash.paparazzi.PaparazziSdk
import org.junit.Assert.assertEquals
import org.junit.Test

class ComposeFrameDispatchTest {
  @Test
  fun autoFocusedFieldDeliversItsFocusInteractionBeforeCapture() {
    var showsFocus = false
    val frames = mutableListOf<Boolean>()
    val sdk = PaparazziSdk { frames += showsFocus }
    sdk.setup()
    sdk.prepare()
    try {
      sdk.snapshot {
        val requester = remember { FocusRequester() }
        LaunchedEffect(Unit) { requester.requestFocus() }

        val interaction = remember { MutableInteractionSource() }
        val focused = interaction.collectIsFocusedAsState().value
        SideEffect { showsFocus = focused }
        BasicTextField(
          state = rememberTextFieldState("Email"),
          modifier = Modifier.focusRequester(requester),
          interactionSource = interaction
        )
      }
    } finally {
      sdk.teardown()
    }
    assertEquals(listOf(true), frames)
  }

  @Test
  fun handlerPostedDuringDialogLayoutRunsAfterCapture() {
    val events = mutableListOf<String>()
    val sdk = PaparazziSdk { events += "capture" }
    sdk.setup()
    sdk.prepare()
    val dialog = Dialog(sdk.context)
    try {
      val root = FrameLayout(sdk.context)
      root.viewTreeObserver.addOnGlobalLayoutListener {
        if (!dialog.isShowing) {
          dialog.show()
          events += "dialog"
          Handler(checkNotNull(Looper.myLooper())).postAtTime({ events += "handler" }, 0L)
        }
      }
      sdk.snapshot(root)
      assertEquals(listOf("dialog", "capture"), events.take(2))
    } finally {
      dialog.dismiss()
      sdk.teardown()
    }
  }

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
