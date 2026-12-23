package app.cash.paparazzi.plugin.test.library

import androidx.compose.ui.tooling.preview.Preview
import app.cash.paparazzi.annotations.Paparazzi

@Paparazzi
@Preview(name = "Light", uiMode = 0x10)
@Preview(name = "Dark", uiMode = 0x20)
annotation class LibrarySnapshot
