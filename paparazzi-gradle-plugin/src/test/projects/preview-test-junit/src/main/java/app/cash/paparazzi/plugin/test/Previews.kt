package app.cash.paparazzi.plugin.test

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import androidx.compose.ui.tooling.preview.PreviewWrapper
import androidx.compose.ui.tooling.preview.PreviewWrapperProvider
import androidx.compose.ui.unit.dp
import app.cash.paparazzi.annotations.Paparazzi

@Composable
private fun Label(text: String) {
  val configuration = LocalConfiguration.current
  Column(Modifier.padding(8.dp)) {
    Text(text)
    Text("inspection=${LocalInspectionMode.current}, dark=${isSystemInDarkTheme()}")
    Text("direction=${LocalLayoutDirection.current}")
    Text("screen=${configuration.screenWidthDp}x${configuration.screenHeightDp}dp")
  }
}

@Paparazzi
@Preview
@Preview(widthDp = 240, heightDp = 160, showBackground = true, backgroundColor = 0xFFFFC107)
@Preview(uiMode = 0x21, fontScale = 1.5f)
@Preview(locale = "ar")
@Composable
fun Configured() {
  Label("Configured")
}

class NameProvider : PreviewParameterProvider<String> {
  override val values = sequenceOf("Ada", "Grace")
}

@Paparazzi
@Preview
@Composable
fun Parameterized(@PreviewParameter(NameProvider::class) name: String) {
  Label("Hello, $name")
}

class BorderWrapper : PreviewWrapperProvider {
  @Composable
  override fun Wrap(content: @Composable () -> Unit) {
    Box(Modifier.padding(24.dp)) { content() }
  }
}

@Paparazzi
@Preview
@PreviewWrapper(BorderWrapper::class)
@Composable
fun Wrapped() {
  Label("Wrapped")
}
