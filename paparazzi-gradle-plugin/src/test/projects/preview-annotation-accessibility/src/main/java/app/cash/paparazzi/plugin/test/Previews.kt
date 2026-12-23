package app.cash.paparazzi.plugin.test

import androidx.compose.foundation.layout.Column
import androidx.compose.material.Button
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import app.cash.paparazzi.annotations.Paparazzi

@Paparazzi
@Preview
@Composable
fun SignIn() {
  Column {
    Text("Welcome back")
    Button(onClick = {}) { Text("Sign in") }
  }
}

class LabelProvider : PreviewParameterProvider<String> {
  override val values = sequenceOf("Save", "Cancel")
}

@Paparazzi
@Preview
@Composable
fun Labeled(@PreviewParameter(LabelProvider::class) label: String) {
  Button(onClick = {}) { Text(label) }
}
