package app.cash.paparazzi.plugin.test

import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview

@Preview
@Composable
fun NotSnapshotted() {
  Text("Not snapshotted")
}
