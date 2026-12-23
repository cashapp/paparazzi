package app.cash.paparazzi.sample

import android.content.res.Configuration.UI_MODE_NIGHT_YES
import android.content.res.Configuration.UI_MODE_TYPE_NORMAL
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Surface
import androidx.compose.material.Text
import androidx.compose.material.darkColors
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.tooling.preview.Devices
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import androidx.compose.ui.tooling.preview.PreviewWrapper
import androidx.compose.ui.tooling.preview.PreviewWrapperProvider
import androidx.compose.ui.unit.dp
import app.cash.paparazzi.annotations.Paparazzi

@Composable
private fun PreviewLabel(text: String) {
  Column(Modifier.padding(16.dp)) {
    Text(text)
    Text("inspection=${LocalInspectionMode.current}, dark=${isSystemInDarkTheme()}")
    Text("direction=${LocalLayoutDirection.current}")
    Text("screen=${LocalConfiguration.current.screenWidthDp}x${LocalConfiguration.current.screenHeightDp}dp")
  }
}

@Paparazzi
@Preview
@Composable
fun DefaultPreview() {
  PreviewLabel("Default")
}

@Paparazzi
@Preview(
  name = "Configured", device = Devices.PIXEL_4, fontScale = 1.5f,
  uiMode =
  UI_MODE_NIGHT_YES or UI_MODE_TYPE_NORMAL
)
@Preview(name = "Sized", widthDp = 200, heightDp = 120, showBackground = true, backgroundColor = 0xFFFFC107)
@Preview(name = "Arabic", locale = "ar")
@Composable
fun ConfiguredPreview() {
  PreviewLabel("Configured")
}

class GreetingProvider : PreviewParameterProvider<String> {
  override val values: Sequence<String> = sequenceOf("Hello", "Bonjour")
}

@Paparazzi
@Preview
@Composable
fun ParameterizedPreview(@PreviewParameter(GreetingProvider::class) greeting: String) {
  PreviewLabel(greeting)
}

class DarkThemeWrapper : PreviewWrapperProvider {
  @Composable
  override fun Wrap(content: @Composable () -> Unit) {
    MaterialTheme(colors = darkColors()) {
      Surface(Modifier.padding(8.dp)) { content() }
    }
  }
}

@Paparazzi
@Preview
@PreviewWrapper(DarkThemeWrapper::class)
@Composable
fun WrappedPreview() {
  PreviewLabel("Wrapped")
}

/** A custom marker: every function annotated with it gets a light and a large-font snapshot. */
@Paparazzi
@Preview(name = "Default")
@Preview(name = "Large font", fontScale = 1.3f)
annotation class FontScaleSnapshots

@FontScaleSnapshots
@Composable
fun MetaAnnotatedPreview() {
  PreviewLabel("Meta-annotated")
}
