package app.cash.paparazzi.plugin.test

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import androidx.compose.ui.tooling.preview.PreviewWrapper
import androidx.compose.ui.tooling.preview.PreviewWrapperProvider
import androidx.compose.ui.unit.dp
import app.cash.paparazzi.annotations.Paparazzi

@Paparazzi
@Preview
@Composable
fun Simple() {
  Text("Simple")
}

@Paparazzi
@Preview(fontScale = 1.5f, uiMode = 0x21, locale = "fr", device = "id:pixel_6")
@Preview(widthDp = 200, heightDp = 100, showBackground = true, backgroundColor = 0xFF00FF00)
@Composable
fun Configured() {
  Text("Configured")
}

class GreetingProvider : PreviewParameterProvider<String> {
  override val values = sequenceOf("Hello", "Hola")
}

@Paparazzi
@Preview
@Composable
fun Parameterized(@PreviewParameter(GreetingProvider::class) greeting: String) {
  Text(greeting)
}

object PaddingWrapper : PreviewWrapperProvider {
  @Composable
  override fun Wrap(content: @Composable () -> Unit) {
    Box(Modifier.padding(16.dp)) { content() }
  }
}

@Paparazzi
@Preview
@PreviewWrapper(PaddingWrapper::class)
@Composable
fun Wrapped() {
  Text("Wrapped")
}

@Paparazzi
@Preview
@Composable
fun `Readable name`() {
  Text("Readable name")
}
