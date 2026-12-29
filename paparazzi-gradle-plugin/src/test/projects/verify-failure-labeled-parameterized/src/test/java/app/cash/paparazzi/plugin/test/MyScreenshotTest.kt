package app.cash.paparazzi.plugin.test

import android.widget.LinearLayout
import app.cash.paparazzi.Paparazzi
import com.google.testing.junit.testparameterinjector.TestParameter
import com.google.testing.junit.testparameterinjector.TestParameterInjector
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(TestParameterInjector::class)
class MyScreenshotTest(
  @TestParameter val mode: Mode
) {
  enum class Mode { LightMode }

  @get:Rule
  val paparazzi = Paparazzi()

  @Test
  fun screenshot() {
    paparazzi.snapshot(LinearLayout(paparazzi.context), name = "on_track")
  }
}
