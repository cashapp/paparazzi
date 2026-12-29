package app.cash.paparazzi.sample

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import app.cash.paparazzi.accessibility.AccessibilityRenderExtension
import org.junit.Rule
import org.junit.Test

class AccessibilityFirstFrameScrollTest {
  @get:Rule
  val paparazzi = Paparazzi(
    deviceConfig = DeviceConfig.NEXUS_5.copy(screenWidth = 480, screenHeight = 480),
    renderExtensions = setOf(AccessibilityRenderExtension())
  )

  @Test
  fun highlightsFollowItemsRepositionedDuringFirstLayout() {
    paparazzi.snapshot {
      val labels = listOf("Oct", "Nov", "December 2026")
      val selectedIndex = labels.lastIndex
      val listState = rememberLazyListState(initialFirstVisibleItemIndex = selectedIndex)
      var centered by remember { mutableStateOf(false) }

      BoxWithConstraints(Modifier.fillMaxWidth()) {
        LazyRow(
          state = listState,
          contentPadding = PaddingValues(horizontal = maxWidth / 2),
          modifier = Modifier.fillMaxWidth().onPlaced {
            // Center the selected item once its width is known.
            if (centered) return@onPlaced
            val item = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == selectedIndex }
              ?: return@onPlaced
            listState.requestScrollToItem(selectedIndex, item.size / 2)
            centered = true
          }
        ) {
          itemsIndexed(labels) { index, label ->
            val selected = index == selectedIndex
            Box(
              Modifier.height(36.dp)
                .background(if (selected) Color(0xffadced9) else Color.White)
                .toggleable(selected, role = Role.Checkbox, onValueChange = {})
                .padding(horizontal = 16.dp),
              contentAlignment = Alignment.Center
            ) {
              Text(label)
            }
          }
        }
      }
    }
  }
}
