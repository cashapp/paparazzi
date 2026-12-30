package app.cash.paparazzi.plugin.test.library

import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import app.cash.paparazzi.annotations.Paparazzi

@Paparazzi
@Preview
@Composable
fun LibraryPreview() {
  Text("LibraryPreview")
}
