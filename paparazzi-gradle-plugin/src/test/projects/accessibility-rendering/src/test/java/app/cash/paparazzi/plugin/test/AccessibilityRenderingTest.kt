package app.cash.paparazzi.plugin.test

import android.content.Context
import android.text.Editable
import android.view.View
import android.view.View.GONE
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.progressSemantics
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.invisibleToUser
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.unit.dp
import androidx.core.view.AccessibilityDelegateCompat
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import app.cash.paparazzi.accessibility.AccessibilityRenderExtension
import com.android.ide.common.rendering.api.SessionParams.RenderingMode
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalComposeUiApi::class)
class AccessibilityRenderingTest {
  @get:Rule
  val paparazzi = Paparazzi(
    theme = "Theme.AppCompat.Light.NoActionBar",
    deviceConfig = DeviceConfig.PIXEL,
    renderExtensions = setOf(AccessibilityRenderExtension())
  )

  @Test
  fun `mixed compose usage`() {
    val mixedView = MixedView(paparazzi.context)
    paparazzi.snapshot(mixedView)
  }

  @Test
  fun dropDownMaterial3() {
    paparazzi.snapshot {
      Box(Modifier.fillMaxSize()) {
        DropdownMenu(
          expanded = true,
          onDismissRequest = { }
        ) {
          DropdownMenuItem(
            text = {
              Text(
                text = "Label 1"
              )
            },
            onClick = {}
          )
          DropdownMenuItem(
            text = {
              Text(
                text = "Label 2"
              )
            },
            onClick = {}
          )
          DropdownMenuItem(
            text = {
              Text(
                text = "Label 3"
              )
            },
            onClick = {}
          )
        }
      }
    }
  }

  @Test
  @OptIn(ExperimentalMaterial3Api::class)
  fun modalBottomSheetMaterial3() {
    paparazzi.snapshot {
      ModalBottomSheet(
        onDismissRequest = {},
        sheetState = SheetState(
          skipPartiallyExpanded = true,
          initialValue = SheetValue.Expanded,
          positionalThreshold = { 1f },
          velocityThreshold = { 1f },
          skipHiddenState = true
        )
      ) {
        Text(text = "Text 2")
      }
      Text(modifier = Modifier.wrapContentSize(), text = "Text 1")
    }
  }

  @Test
  fun alertDialogMaterial3() {
    paparazzi.snapshot {
      // Bright background content makes the dialog's dim scrim visually unmistakable:
      // if the scrim is dropped, the background renders fully saturated and the
      // snapshot diff is large.
      Column(Modifier.fillMaxSize()) {
        Box(
          Modifier
            .weight(1f)
            .fillMaxSize()
            .background(Color(0xFFFF9800))
        ) {
          Text(modifier = Modifier.wrapContentSize(), text = "Background top")
        }
        Box(
          Modifier
            .weight(1f)
            .fillMaxSize()
            .background(Color(0xFF4CAF50))
        ) {
          Text(modifier = Modifier.wrapContentSize(), text = "Background bottom")
        }
      }
      AlertDialog(
        onDismissRequest = {},
        title = { Text(text = "Dialog title") },
        text = { Text(text = "Dialog message over a dimmed background") },
        confirmButton = {
          TextButton(onClick = {}) {
            Text(text = "Confirm")
          }
        },
        dismissButton = {
          TextButton(onClick = {}) {
            Text(text = "Dismiss")
          }
        }
      )
    }
  }

  @Test
  fun `verify changing view hierarchy order doesn't change accessibility colors`() {
    val mixedView = MixedView(paparazzi.context).apply {
      addView(
        ComposeView(context).apply {
          id = 10
          setContent {
            Box(modifier = Modifier.size(50.dp)) {}
          }
        },
        0,
        LinearLayout.LayoutParams(0, 0)
      )
    }
    paparazzi.snapshot(mixedView)
  }

  @Test
  fun `verify clear and set semantics`() {
    paparazzi.snapshot {
      Box(modifier = Modifier.clickable {}) {
        Column(
          modifier = Modifier.clearAndSetSemantics {
            contentDescription = "OVERRIDDEN CONTENT DESCRIPTION"
          }
        ) {
          Text(text = "Text")
        }
      }
    }
  }

  @Test
  fun `verify hidden ComposeView content is not in legend`() {
    val view = ComposeView(paparazzi.context).apply {
      visibility = GONE
      setContent {
        Column {
          Text(text = "Text 1")
          Text(text = "Text 2")
        }
      }
    }

    paparazzi.snapshot(view)
  }

  @Test
  fun `verify hidden views are not in legend`() {
    val view = ComposeView(paparazzi.context).apply {
      setContent {
        Column {
          Text(
            modifier = Modifier
              .semantics {
                invisibleToUser()
              },
            text = "Text invisible to user"
          )
          Text(
            modifier = Modifier
              .alpha(0f),
            text = "Text with zero alpha"
          )
          Box(
            modifier = Modifier
              .size(0.dp)
              .clickable(enabled = false, onClick = {})
              .semantics {
                hideFromAccessibility()
              }
          )
          Text(text = "Text that is visible!")
        }
      }
    }

    paparazzi.snapshot(view)
  }

  @Test
  fun `verify no hide descendants prunes accessibility subtree`() {
    val view = LinearLayout(paparazzi.context).apply {
      orientation = LinearLayout.VERTICAL
      addView(
        LinearLayout(context).apply {
          orientation = LinearLayout.VERTICAL
          importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
          addView(TextView(context).apply { text = "Hidden classic descendant" })
          addView(
            ComposeView(context).apply {
              setContent { Text("Hidden Compose descendant") }
            }
          )
        }
      )
      addView(
        LinearLayout(context).apply {
          importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
          addView(TextView(context).apply { text = "Visible descendant" })
        }
      )
    }

    paparazzi.snapshot(view)
  }

  @Test
  fun legendDoesNotScale() {
    paparazzi.unsafeUpdateConfig(deviceConfig = DeviceConfig.PIXEL.copy(fontScale = 2.0f))
    paparazzi.snapshot {
      Column(Modifier.background(Color.LightGray)) {
        androidx.compose.material.Text("Some text that will appear scaled in the UI, but not scaled in the legend")
      }
    }
  }

  @Test(expected = IllegalStateException::class)
  fun renderingModeSHRINKThrowsException() {
    paparazzi.unsafeUpdateConfig(renderingMode = RenderingMode.SHRINK)
    paparazzi.snapshot {
      Column(Modifier.background(Color.LightGray)) {
        Text("SHRINK and AccessibilityRenderExtension are not supported together")
      }
    }
  }

  @Test
  fun `verify progress semantic information represented`() {
    val view = ComposeView(paparazzi.context).apply {
      setContent {
        Column {
          Slider(
            value = 0.5f,
            onValueChange = { _ -> },
            valueRange = 0f..1f
          )
          CircularProgressIndicator(
            modifier = Modifier.progressSemantics()
          )
          Slider(
            modifier = Modifier.semantics {
              contentDescription = "Volume Slider"
              setProgress("Adjust volume") { _ -> true }
            },
            value = 0.26f,
            onValueChange = { _ -> },
            valueRange = 0f..1f
          )
        }
      }
    }

    paparazzi.snapshot(view)
  }

  @Test
  fun `verify link annotation and custom actions`() {
    val view = ComposeView(paparazzi.context).apply {
      setContent {
        Column {
          // Test link annotation
          val annotatedString = buildAnnotatedString {
            append("Visit ")
            pushLink(LinkAnnotation.Url("https://www.example.com"))
            append("Url ")
            pop()
            pushLink(LinkAnnotation.Clickable(tag = "CLICK") {})
            append("Clickable")
            pop()
          }

          Text(text = annotatedString)

          // Test custom actions
          Box(
            modifier = Modifier
              .size(100.dp)
              .background(Color.LightGray)
              .semantics(mergeDescendants = true) {
                customActions = listOf(
                  CustomAccessibilityAction("Action 1") { true },
                  CustomAccessibilityAction("Action 2") { true }
                )
              }
          ) {
            Text("Box with custom actions")
          }
        }
      }
    }

    paparazzi.snapshot(view)
  }

  @Test
  fun `verify view custom actions`() {
    val view = buildViewWithCustomActions(paparazzi.context)
    paparazzi.snapshot(view, name = "custom-actions")
  }

  @Test
  fun `verify compose live region`() {
    val view = ComposeView(paparazzi.context).apply {
      setContent {
        Column {
          Box(
            modifier = Modifier
              .size(100.dp)
              .background(Color.LightGray)
              .semantics(mergeDescendants = true) {
                liveRegion = LiveRegionMode.Polite
              }
          ) {
            Text("Box with live region")
          }
        }
      }
    }

    paparazzi.snapshot(view)
  }

  @Test
  fun `verify view live region`() {
    val view = LinearLayout(paparazzi.context).apply {
      addView(
        TextView(paparazzi.context).apply {
          text = "Live Region Text"
          accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_ASSERTIVE
        }
      )
    }

    paparazzi.snapshot(view)
  }

  @Test
  fun `verify view EditText`() {
    val view = LinearLayout(paparazzi.context).apply {
      addView(
        EditText(context).apply {
          text = Editable.Factory.getInstance().newEditable("Text input box")
        }
      )
    }

    paparazzi.snapshot(view)
  }

  @Test
  fun `verify compose list semantics`() {
    paparazzi.snapshot {
      LazyColumn {
        items(4) {
          Text(text = "Item = $it")
        }
        item {
          // Box Nesting on purpose
          Box {
            Box {
              Text(text = "Item = 5")
            }
          }
        }
        // Shouldn't be included in the legend
        item {
          Box { Spacer(Modifier.height(16.dp)) }
        }
      }
    }
  }

  @Test
  fun `verify view list semantics`() {
    val listView = ListView(paparazzi.context)
    listView.adapter = object : android.widget.ArrayAdapter<String>(
      paparazzi.context,
      android.R.layout.simple_list_item_1,
      listOf("Item = 0", "Item = 1", "Item = 2", "Item = 3", "Item = 4", "")
    ) {
      override fun getView(position: Int, convertView: View?, parent: android.view.ViewGroup): View {
        if (position == 5) {
          return View(paparazzi.context)
        }

        val view = super.getView(position, convertView, parent)
        view.contentDescription = "Item = $position"
        return view
      }
    }

    paparazzi.snapshot(listView)
  }

  @Test
  fun `verify traversalIndex order`() {
    paparazzi.snapshot {
      Column {
        Text(
          text = "Third",
          modifier = Modifier
            .semantics { traversalIndex = 2f }
        )
        Text(
          text = "First",
          modifier = Modifier
            .semantics { traversalIndex = -1f }
        )
        Text(
          // Displayed second as the default traversalIndex is 0
          text = "Second"
        )
      }
    }
  }

  @Test
  fun `verify view accessibilityTraversalBefore order`() {
    val view = LinearLayout(paparazzi.context).apply {
      orientation = LinearLayout.VERTICAL

      // Create views with IDs
      val textView1 = TextView(context).apply {
        id = View.generateViewId()
        text = "Third"
        contentDescription = "Third"
      }

      val textView2 = TextView(context).apply {
        id = View.generateViewId()
        text = "First"
        contentDescription = "First"
        // This view should come before textView1
        accessibilityTraversalBefore = textView1.id
      }

      val textView3 = TextView(context).apply {
        id = View.generateViewId()
        text = "Second"
        contentDescription = "Second"
        // This view should come before textView1 (but after textView2)
        accessibilityTraversalBefore = textView1.id
      }

      // Add in visual order: Third, First, Second
      addView(textView1)
      addView(textView2)
      addView(textView3)
      // Expected accessibility order: First, Second, Third
    }

    paparazzi.snapshot(view)
  }

  @Test
  fun `verify view accessibilityTraversalAfter order`() {
    val view = LinearLayout(paparazzi.context).apply {
      orientation = LinearLayout.VERTICAL

      // Create views with IDs
      val textView1 = TextView(context).apply {
        id = View.generateViewId()
        text = "First"
        contentDescription = "First"
      }

      val textView3 = TextView(context).apply {
        id = View.generateViewId()
        text = "Second"
        contentDescription = "Second"
        // This view should come after textView1
        accessibilityTraversalAfter = textView1.id
      }

      val textView2 = TextView(context).apply {
        id = View.generateViewId()
        text = "Third"
        contentDescription = "Third"
        // This view should come after textView3
        accessibilityTraversalAfter = textView3.id
      }

      // Add in visual order: First, Third, Second
      addView(textView1)
      addView(textView2)
      addView(textView3)
      // Expected accessibility order: First, Second, Third
    }

    paparazzi.snapshot(view)
  }

  @Test
  fun `verify view accessibilityTraversal cycle fallback to layout order`() {
    val view = LinearLayout(paparazzi.context).apply {
      orientation = LinearLayout.VERTICAL

      // Create views with IDs that form a cycle
      val textView1 = TextView(context).apply {
        id = View.generateViewId()
        text = "View A"
        contentDescription = "View A"
      }

      val textView2 = TextView(context).apply {
        id = View.generateViewId()
        text = "View B"
        contentDescription = "View B"
      }

      val textView3 = TextView(context).apply {
        id = View.generateViewId()
        text = "View C"
        contentDescription = "View C"
      }

      // Create a cycle: A -> B -> C -> A
      textView1.accessibilityTraversalAfter = textView3.id // A comes after C
      textView2.accessibilityTraversalAfter = textView1.id // B comes after A
      textView3.accessibilityTraversalAfter = textView2.id // C comes after B

      // Add in layout order: A, B, C
      addView(textView1)
      addView(textView2)
      addView(textView3)
      // Expected: Cycle detected, falls back to layout order: A, B, C
    }

    paparazzi.snapshot(view)
  }

  @Test
  fun `verify blank text excluded from merged accessibility labels`() {
    paparazzi.snapshot {
      Column(
        modifier = Modifier.semantics(mergeDescendants = true) {}
      ) {
        Text("$356.21")
        Text("")
      }
    }
  }

  @Test
  fun `verify whitespace-only text excluded from merged accessibility labels`() {
    paparazzi.snapshot {
      Column(
        modifier = Modifier.semantics(mergeDescendants = true) {}
      ) {
        Text("Balance")
        Text("   ")
        Text("$100.00")
      }
    }
  }

  @Test
  fun `verify merged control legend excludes filtered labels`() {
    paparazzi.snapshot {
      Column(
        modifier = Modifier.semantics(mergeDescendants = true) {
          role = Role.Checkbox
          stateDescription = "Unavailable"
          toggleableState = ToggleableState.On
          disabled()
        }
      ) {
        Text("Notifications")
        Text("   ")
        Text("Alerts")
        Text("Transparent label", modifier = Modifier.alpha(0f).semantics { heading() })
        Text("Hidden label", modifier = Modifier.semantics { hideFromAccessibility() })
      }
    }
  }

  @Test
  fun `verify merged node with only filtered labels is not in legend`() {
    paparazzi.snapshot {
      Column {
        Text("Visible")
        Column(modifier = Modifier.semantics(mergeDescendants = true) {}) {
          Text("   ")
          Text("Transparent label", modifier = Modifier.alpha(0f))
        }
      }
    }
  }

  @Test
  fun `verify selected state is only shown for tabs`() {
    paparazzi.snapshot {
      Column {
        Text(
          text = "Step",
          modifier = Modifier.semantics {
            role = Role.Tab
            selected = true
            stateDescription = "Completed"
          }
        )
        Text(
          text = "Option",
          modifier = Modifier.semantics {
            selected = true
            stateDescription = "Completed"
          }
        )
      }
    }
  }

  @Test
  fun `verify traversalIndex group keeps descendant order`() {
    paparazzi.snapshot {
      Column {
        Text(text = "Last", modifier = Modifier.semantics { traversalIndex = 1f })
        Column(modifier = Modifier.semantics { traversalIndex = -1f }) {
          Text("First")
          Text("Second")
        }
        Text("Third")
      }
    }
  }

  @Test
  fun `verify missing descriptions are flagged`() {
    paparazzi.snapshot {
      Column {
        // Flagged: an icon-only button whose icon has no description.
        IconButton(onClick = {}) {
          Icon(Icons.Default.Favorite, contentDescription = null)
        }
        // Flagged: clickable with no other semantics.
        Box(modifier = Modifier.size(48.dp).background(Color.LightGray).clickable {})
        // Flagged: a role alone is not a description.
        Box(modifier = Modifier.size(48.dp).background(Color.Gray).clickable(role = Role.Button) {})
        // Flagged: a checkbox with no label.
        Checkbox(checked = true, onCheckedChange = {})
        // Not flagged: labelled by its icon's description or its text.
        IconButton(onClick = {}) {
          Icon(Icons.Default.Favorite, contentDescription = "Favorite")
        }
        TextButton(onClick = {}) {
          Text(text = "Save")
        }
      }
    }
  }

  @Test
  fun `verify nested missing descriptions and inline links`() {
    paparazzi.snapshot {
      Column {
        // Flagged: unlabeled IconButton inside a clickable Card is its own merge boundary.
        Card(onClick = {}) {
          Row {
            Text("Notifications")
            IconButton(onClick = {}) {
              Icon(Icons.Default.Favorite, contentDescription = null)
            }
          }
        }
        // Flagged: unlabeled IconButton inside a clickable Row is its own merge boundary.
        Row(Modifier.clickable {}) {
          Text("Wi-Fi")
          IconButton(onClick = {}) {
            Icon(Icons.Default.Favorite, contentDescription = null)
          }
        }
        // Not flagged: non-merging click action is absorbed by the labeled merging parent.
        Box(Modifier.semantics(mergeDescendants = true) { contentDescription = "Container" }) {
          Box(Modifier.size(48.dp).semantics { onClick { true } })
        }
        // Not flagged: inline text link is announced through its enclosing text.
        Row(Modifier.clickable {}) {
          Text(
            buildAnnotatedString {
              append("Read the ")
              pushLink(LinkAnnotation.Clickable(tag = "terms") {})
              append("terms")
              pop()
            }
          )
        }
      }
    }
  }

  private fun buildViewWithCustomActions(context: Context) =
    LinearLayout(context).apply {
      addView(
        Button(context).apply {
          text = "Actions Button"
          ViewCompat.setAccessibilityDelegate(
            this,
            object : AccessibilityDelegateCompat() {
              override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfoCompat) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                info.addAction(
                  AccessibilityNodeInfoCompat.AccessibilityActionCompat(
                    AccessibilityNodeInfoCompat.ACTION_CLICK,
                    "Custom Click Action"
                  )
                )
                info.addAction(
                  AccessibilityNodeInfoCompat.AccessibilityActionCompat(
                    AccessibilityNodeInfoCompat.ACTION_LONG_CLICK,
                    "Custom Long Press Action"
                  )
                )
              }
            }
          )
        }
      )
    }
}
