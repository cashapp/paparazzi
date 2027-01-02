package app.cash.paparazzi.sample

import android.animation.ValueAnimator
import android.view.animation.DecelerateInterpolator
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.material.BottomNavigation
import androidx.compose.material.BottomNavigationItem
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.ScreenOrientation.LANDSCAPE
import org.junit.Rule
import org.junit.Test

class ComposeBottomBarAnimationTest {
  @get:Rule
  val paparazzi = Paparazzi(
    deviceConfig = DeviceConfig(screenWidth = 640, screenHeight = 240, orientation = LANDSCAPE)
  )

  @Test
  fun bottomBarSlidesInImmediately() {
    val tabs = listOf(
      "Home" to Icons.Default.Home,
      "Saved" to Icons.Default.Favorite,
      "Settings" to Icons.Default.Settings
    )
    val barHeight = 56.dp

    paparazzi.gif(start = 0L, end = 400L, fps = 20) {
      var hiddenFraction by remember { mutableFloatStateOf(1f) }
      DisposableEffect(Unit) {
        val animator = ValueAnimator.ofFloat(1f, 0f).apply {
          duration = 300L
          interpolator = DecelerateInterpolator()
          addUpdateListener { hiddenFraction = it.animatedValue as Float }
          start()
        }
        onDispose { animator.cancel() }
      }

      Box(
        modifier = Modifier.fillMaxSize().background(Color(0xFFF1F5F9)),
        contentAlignment = Alignment.BottomCenter
      ) {
        BottomNavigation(
          modifier = Modifier.offset { IntOffset(0, (barHeight * hiddenFraction).roundToPx()) },
          backgroundColor = Color(0xFF172554),
          contentColor = Color.White,
          elevation = 0.dp
        ) {
          tabs.forEach { (label, icon) ->
            BottomNavigationItem(
              selected = label == "Home",
              onClick = {},
              icon = { Icon(icon, contentDescription = null) },
              label = { Text(label) }
            )
          }
        }
      }
    }
  }
}
