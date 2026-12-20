package app.cash.paparazzi.plugin.test

import app.cash.paparazzi.Paparazzi
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class TestClasspathResourcesTest {
  @get:Rule
  val paparazzi = Paparazzi()

  @Test
  fun testOnlyLibraryResource() {
    assertEquals("this is from lib", paparazzi.context.getString(com.example.mylibrary.R.string.lib))
  }
}
