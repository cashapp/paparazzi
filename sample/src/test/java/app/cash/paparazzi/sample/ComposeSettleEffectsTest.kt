package app.cash.paparazzi.sample

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

// Regression tests for https://github.com/cashapp/paparazzi/issues/2627
class ComposeSettleEffectsTest {
  @get:Rule
  val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5)

  /** The bar is only measured during layout. An effect then scrolls the last item above it. */
  @Test
  fun listScrollsAboveMeasuredBar() {
    paparazzi.snapshot {
      var barHeightPx by remember { mutableIntStateOf(0) }
      val listState = remember { LazyListState(firstVisibleItemIndex = 30) }
      LaunchedEffect(barHeightPx) { listState.scrollToItem(29) }

      Box(Modifier.fillMaxSize().background(Color.White)) {
        LazyColumn(
          modifier = Modifier.fillMaxSize(),
          state = listState,
          contentPadding = PaddingValues(bottom = with(LocalDensity.current) { barHeightPx.toDp() })
        ) {
          items(30) { Text("Item $it", Modifier.padding(16.dp)) }
        }
        Text(
          text = "Bar",
          modifier = Modifier
            .align(Alignment.BottomStart)
            .fillMaxWidth()
            .onSizeChanged { barHeightPx = it.height }
            .background(Color.LightGray)
            .padding(32.dp)
        )
      }
    }
  }

  @Test
  fun effectsThatLaunchEffectsAllRun() {
    val launched = mutableListOf<Int>()

    paparazzi.snapshot {
      var step by remember { mutableIntStateOf(0) }
      LaunchedEffect(step) {
        launched += step
        if (step < 3) step++
      }
      Text("Step $step")
    }

    assertEquals(listOf(0, 1, 2, 3), launched)
  }
}
