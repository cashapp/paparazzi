package app.cash.paparazzi.sample

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material.Button
import androidx.compose.material.OutlinedTextField
import androidx.compose.material.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import app.cash.paparazzi.accessibility.AccessibilityRenderExtension
import com.android.ide.common.rendering.api.SessionParams.RenderingMode
import com.google.testing.junit.testparameterinjector.TestParameter
import com.google.testing.junit.testparameterinjector.TestParameterInjector
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(TestParameterInjector::class)
class ComposeSoftKeyboardTest(@TestParameter mode: Mode) {
  enum class Mode { SHRINK, NORMAL, ACCESSIBILITY }

  @get:Rule
  val paparazzi = Paparazzi(
    deviceConfig = DeviceConfig.PIXEL_5,
    renderingMode = if (mode == Mode.SHRINK) RenderingMode.SHRINK else RenderingMode.NORMAL,
    renderExtensions = if (mode == Mode.ACCESSIBILITY) setOf(AccessibilityRenderExtension()) else emptySet()
  )

  @Test
  fun focusedTextFieldWithBottomAction() {
    paparazzi.snapshot {
      val focusRequester = remember { FocusRequester() }
      LaunchedEffect(Unit) { check(focusRequester.requestFocus()) }

      Column(Modifier.fillMaxSize().background(Color.White).padding(16.dp)) {
        OutlinedTextField(
          state = rememberTextFieldState(),
          label = { Text("Name") },
          modifier = Modifier.fillMaxWidth().focusRequester(focusRequester)
        )
        Spacer(Modifier.weight(1f))
        // The button exposes IME insets even if the keyboard window is drawn offscreen.
        Button(onClick = {}, modifier = Modifier.fillMaxWidth().imePadding()) {
          Text("Next")
        }
      }
    }
  }
}
