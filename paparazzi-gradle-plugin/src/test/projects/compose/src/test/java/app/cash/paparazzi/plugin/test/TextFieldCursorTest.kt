package app.cash.paparazzi.plugin.test

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue.Expanded
import androidx.compose.material3.rememberStandardBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.unit.dp
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import org.junit.Rule
import org.junit.Test

class TextFieldCursorTest {
  @get:Rule
  val paparazzi = Paparazzi(
    theme = "android:Theme.Material.Light.NoActionBar",
    deviceConfig = DeviceConfig.NEXUS_5.copy(screenWidth = 500, screenHeight = 600)
  )

  @OptIn(ExperimentalComposeUiApi::class)
  @Test
  fun mainWindow() {
    paparazzi.snapshot {
      InterceptPlatformTextInput({ _, session ->
        session.startInputMethod { error("A passive snapshot opened a system input connection") }
      }) {
        FocusedTextField()
      }
    }
  }

  @OptIn(ExperimentalMaterial3Api::class)
  @Test
  fun modalBottomSheet() {
    paparazzi.snapshot {
      ModalBottomSheet(
        onDismissRequest = {},
        sheetState = rememberStandardBottomSheetState(initialValue = Expanded, skipHiddenState = false)
      ) {
        FocusedTextField()
      }
    }
  }

  @Composable
  private fun FocusedTextField() {
    val requester = remember { FocusRequester() }
    BasicTextField(
      value = "Cursor",
      onValueChange = {},
      modifier = Modifier.padding(12.dp).focusRequester(requester),
      cursorBrush = SolidColor(Color.Magenta)
    )
    LaunchedEffect(requester) { requester.requestFocus() }
  }
}
