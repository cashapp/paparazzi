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
fun HelloPaparazzi() {
  Text("Hello, Paparazzi")
}

@Paparazzi
@Preview(widthDp = 200, heightDp = 100, showBackground = true, backgroundColor = 0xFF00FF00)
@Preview(fontScale = 2f)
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

class PaddingWrapper : PreviewWrapperProvider {
  @Composable
  override fun Wrap(content: @Composable () -> Unit) {
    Box(Modifier.padding(24.dp)) { content() }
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
@Preview(locale = "ar")
annotation class ArabicSnapshot

@ArabicSnapshot
@Composable
fun MetaAnnotated() {
  Text("Meta-annotated")
}
