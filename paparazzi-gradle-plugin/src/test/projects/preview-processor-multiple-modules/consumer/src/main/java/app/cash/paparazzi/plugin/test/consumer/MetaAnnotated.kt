package app.cash.paparazzi.plugin.test.consumer

import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import app.cash.paparazzi.plugin.test.library.LibrarySnapshot

@LibrarySnapshot
@Composable
fun MetaAnnotatedPreview() {
  Text("Meta-annotated")
}
