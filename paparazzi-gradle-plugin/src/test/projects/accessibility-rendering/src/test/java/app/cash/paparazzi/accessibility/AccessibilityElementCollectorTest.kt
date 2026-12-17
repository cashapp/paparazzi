package app.cash.paparazzi.accessibility

import android.graphics.Rect
import android.view.View
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.unit.dp
import app.cash.paparazzi.Paparazzi
import app.cash.paparazzi.Snapshot
import app.cash.paparazzi.SnapshotHandler
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import java.awt.image.BufferedImage

class AccessibilityElementCollectorTest {
  @get:Rule
  val paparazzi = Paparazzi(
    snapshotHandler = object : SnapshotHandler {
      override fun newFrameHandler(snapshot: Snapshot, frameCount: Int, fps: Int) =
        object : SnapshotHandler.FrameHandler {
          override fun handle(image: BufferedImage) = Unit
          override fun close() = Unit
        }
      override fun close() = Unit
    }
  )

  private val collector = AccessibilityElementCollector()

  @Test
  fun `merged controls retain structured metadata and legend order`() {
    var element: AccessibilityElement? = null
    paparazzi.snapshot {
      val root = LocalView.current as ViewRootForTest
      SemanticsLayout(
        Modifier.drawWithContent {
          drawContent()
          val owner = root.semanticsOwner
          val node = owner.getAllSemanticsNodes(true).single {
            it.config.getOrNull(SemanticsProperties.Role) == Role.Checkbox
          }
          element =
            AccessibilityElement.fromSemanticsNode(node, Rect(0, 0, 100, 100), owner.getAllSemanticsNodes(false))
        }.semantics(mergeDescendants = true) {
          role = Role.Checkbox
          stateDescription = "Unavailable"
          toggleableState = ToggleableState.On
          disabled()
        }
      ) {
        SemanticsLayout(Modifier.semantics { contentDescription = "Notifications" })
        SemanticsLayout(Modifier.semantics { contentDescription = "   " })
        SemanticsLayout(Modifier.semantics { contentDescription = "Alerts" })
        SemanticsLayout(
          Modifier.alpha(0f).semantics {
            contentDescription = "Transparent label"
            heading()
          }
        )
        SemanticsLayout(
          Modifier.semantics {
            contentDescription = "Hidden label"
            hideFromAccessibility()
          }
        )
      }
    }

    val collected = requireNotNull(element)
    assertThat(collected.mainAccessibilityText).isEqualTo("Notifications, Alerts")
    assertThat(collected.role).isEqualTo("Checkbox")
    assertThat(collected.stateDescription).isEqualTo("Unavailable")
    assertThat(collected.toggleableState).isEqualTo("<toggleable>: checked")
    assertThat(collected.disabled).isEqualTo("<disabled>")
    assertThat(collected.heading).isNull()
    assertThat(collected.legendText)
      .isEqualTo("Notifications, Alerts, Unavailable, <toggleable>: checked, Checkbox, <disabled>")
  }

  @Test
  fun `merged nodes with only filtered labels are ignored`() {
    var collected = false
    var element: AccessibilityElement? = null
    paparazzi.snapshot {
      val root = LocalView.current as ViewRootForTest
      SemanticsLayout(
        Modifier.drawWithContent {
          drawContent()
          val owner = root.semanticsOwner
          val node = owner.getAllSemanticsNodes(true).single { it.config.isMergingSemanticsOfDescendants }
          element = AccessibilityElement.fromSemanticsNode(node, Rect(), owner.getAllSemanticsNodes(false))
          collected = true
        }.semantics(mergeDescendants = true) {}
      ) {
        SemanticsLayout(Modifier.semantics { contentDescription = "   " })
        SemanticsLayout(Modifier.alpha(0f).semantics { contentDescription = "Transparent label" })
      }
    }

    assertThat(collected).isTrue()
    assertThat(element).isNull()
  }

  @Test
  fun `state description hides selection except on tabs`() {
    var tab: AccessibilityElement? = null
    var option: AccessibilityElement? = null
    paparazzi.snapshot {
      val root = LocalView.current as ViewRootForTest
      SemanticsLayout(
        Modifier.drawWithContent {
          drawContent()
          val owner = root.semanticsOwner
          fun elementLabelled(label: String) =
            AccessibilityElement.fromSemanticsNode(
              owner.getAllSemanticsNodes(true).single {
                it.config.getOrNull(SemanticsProperties.ContentDescription) == listOf(label)
              },
              Rect(),
              owner.getAllSemanticsNodes(false)
            )
          tab = elementLabelled("Step")
          option = elementLabelled("Option")
        }
      ) {
        SemanticsLayout(
          Modifier.semantics {
            contentDescription = "Step"
            role = Role.Tab
            selected = true
            stateDescription = "Completed"
          }
        )
        SemanticsLayout(
          Modifier.semantics {
            contentDescription = "Option"
            selected = true
            stateDescription = "Completed"
          }
        )
      }
    }

    assertThat(requireNotNull(tab).legendText).isEqualTo("Completed, <selected>, Step, Tab")
    assertThat(requireNotNull(option).legendText).isEqualTo("Completed, Option")
  }

  @Test
  fun `indexed subtree appears once and preserves descendant order`() {
    var labels: List<String>? = null
    var nodeIds: List<Int>? = null
    paparazzi.snapshot {
      val root = LocalView.current as ViewRootForTest
      SemanticsLayout(
        Modifier.drawWithContent {
          drawContent()
          val nodes = with(AccessibilityElementCollector()) {
            root.semanticsOwner.rootSemanticsNode.orderSemanticsNodeGroup()
          }
          nodeIds = nodes.map { it.id }
          labels = nodes.mapNotNull { it.config.getOrNull(SemanticsProperties.ContentDescription)?.singleOrNull() }
        }
      ) {
        SemanticsLayout(
          Modifier.semantics {
            contentDescription = "Last"
            traversalIndex = 1f
          }
        )
        SemanticsLayout(Modifier.semantics { traversalIndex = -1f }) {
          SemanticsLayout(Modifier.semantics { contentDescription = "First" })
          SemanticsLayout(Modifier.semantics { contentDescription = "Second" })
        }
        SemanticsLayout(Modifier.semantics { contentDescription = "Third" })
      }
    }

    assertThat(requireNotNull(labels)).containsExactly("First", "Second", "Third", "Last").inOrder()
    assertThat(requireNotNull(nodeIds)).containsNoDuplicates()
  }

  @Test
  fun `non-merging parent with content description does not suppress missing description on child`() {
    var elements: Set<AccessibilityElement>? = null
    paparazzi.snapshot {
      val root = LocalView.current as ViewRootForTest
      SemanticsLayout(
        Modifier
          .drawWithContent {
            drawContent()
            elements = collector.collect((root.view.parent as? View) ?: root.view, null)
          }
          .semantics { contentDescription = "Container description" }
      ) {
        SemanticsLayout(
          Modifier
            .size(48.dp)
            .clickable(role = Role.Button) {}
        )
      }
    }

    val collected = requireNotNull(elements)
    val buttonElement = collected.firstOrNull { it.role == "Button" || it.id.contains("Button") }
    assertThat(buttonElement).isNotNull()
    assertThat(buttonElement!!.isMissingDescription).isTrue()
    assertThat(buttonElement.id).contains(MISSING_DESCRIPTION_LABEL)
  }

  @Test
  fun `labeled merging parent does not cover separately focusable unlabeled child`() {
    var elements: Set<AccessibilityElement>? = null
    paparazzi.snapshot {
      val root = LocalView.current as ViewRootForTest
      SemanticsLayout(
        Modifier
          .drawWithContent {
            drawContent()
            elements = collector.collect((root.view.parent as? View) ?: root.view, null)
          }
          .semantics(mergeDescendants = true) { contentDescription = "Container description" }
      ) {
        SemanticsLayout(
          Modifier
            .size(48.dp)
            .clickable(role = Role.Button) {}
        )
      }
    }

    // The clickable child is its own merge boundary, so TalkBack announces it without the parent's label.
    val collected = requireNotNull(elements)
    val missing = collected.filter { it.isMissingDescription }
    assertThat(missing).hasSize(1)
    assertThat(missing.single().legendText).contains("Button")
  }

  @Test
  fun `merging parent with grandchild label does not cover separately focusable unlabeled child`() {
    var elements: Set<AccessibilityElement>? = null
    paparazzi.snapshot {
      val root = LocalView.current as ViewRootForTest
      SemanticsLayout(
        Modifier
          .drawWithContent {
            drawContent()
            elements = collector.collect((root.view.parent as? View) ?: root.view, null)
          }
          .semantics(mergeDescendants = true) {}
      ) {
        SemanticsLayout {
          SemanticsLayout(Modifier.semantics { contentDescription = "Descendant label" })
        }
        SemanticsLayout(
          Modifier
            .size(48.dp)
            .clickable(role = Role.Button) {}
        )
      }
    }

    val collected = requireNotNull(elements)
    val missing = collected.filter { it.isMissingDescription }
    assertThat(missing).hasSize(1)
    assertThat(missing.single().legendText).contains("Button")
  }

  @Test
  fun `interactive child absorbed by labeled merging parent is not flagged`() {
    var elements: Set<AccessibilityElement>? = null
    paparazzi.snapshot {
      val root = LocalView.current as ViewRootForTest
      SemanticsLayout(
        Modifier
          .drawWithContent {
            drawContent()
            elements = collector.collect((root.view.parent as? View) ?: root.view, null)
          }
          .semantics(mergeDescendants = true) { contentDescription = "Container description" }
      ) {
        // Not a merge boundary of its own, so its click action is merged into the labeled parent.
        SemanticsLayout(
          Modifier
            .size(48.dp)
            .semantics { onClick { true } }
        )
      }
    }

    val collected = requireNotNull(elements)
    assertThat(collected).isNotEmpty()
    assertThat(collected.none { it.isMissingDescription }).isTrue()
  }

  @Test
  fun `unlabeled IconButton inside clickable Card is flagged`() {
    var elements: Set<AccessibilityElement>? = null
    paparazzi.snapshot {
      val root = LocalView.current as ViewRootForTest
      Box(
        Modifier.drawWithContent {
          drawContent()
          elements = collector.collect((root.view.parent as? View) ?: root.view, null)
        }
      ) {
        Card(onClick = {}) {
          Row {
            Text("Notifications")
            IconButton(onClick = {}) {
              Icon(Icons.Default.Favorite, contentDescription = null)
            }
          }
        }
      }
    }

    val collected = requireNotNull(elements)
    val missing = collected.filter { it.isMissingDescription }
    assertThat(missing).hasSize(1)
    assertThat(missing.single().legendText).contains("Button")
    assertThat(collected.any { !it.isMissingDescription && it.contentDescription.contains("Notifications") }).isTrue()
  }

  @Test
  fun `unlabeled IconButton inside clickable Row is flagged`() {
    var elements: Set<AccessibilityElement>? = null
    paparazzi.snapshot {
      val root = LocalView.current as ViewRootForTest
      Box(
        Modifier.drawWithContent {
          drawContent()
          elements = collector.collect((root.view.parent as? View) ?: root.view, null)
        }
      ) {
        Row(Modifier.clickable {}) {
          Text("Wi-Fi")
          IconButton(onClick = {}) {
            Icon(Icons.Default.Favorite, contentDescription = null)
          }
        }
      }
    }

    val collected = requireNotNull(elements)
    val missing = collected.filter { it.isMissingDescription }
    assertThat(missing).hasSize(1)
    assertThat(missing.single().legendText).contains("Button")
  }

  @Test
  fun `inline text link inside clickable Row is not flagged`() {
    var elements: Set<AccessibilityElement>? = null
    paparazzi.snapshot {
      val root = LocalView.current as ViewRootForTest
      Box(
        Modifier.drawWithContent {
          drawContent()
          elements = collector.collect((root.view.parent as? View) ?: root.view, null)
        }
      ) {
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

    val collected = requireNotNull(elements)
    assertThat(collected).isNotEmpty()
    assertThat(collected.none { it.isMissingDescription }).isTrue()
  }

  @Test
  fun `merging parent without label does not suppress missing description on child`() {
    var elements: Set<AccessibilityElement>? = null
    paparazzi.snapshot {
      val root = LocalView.current as ViewRootForTest
      SemanticsLayout(
        Modifier
          .drawWithContent {
            drawContent()
            elements = collector.collect((root.view.parent as? View) ?: root.view, null)
          }
          .semantics(mergeDescendants = true) {}
      ) {
        SemanticsLayout(
          Modifier
            .size(48.dp)
            .clickable(role = Role.Button) {}
        )
      }
    }

    val collected = requireNotNull(elements)
    assertThat(collected.any { it.isMissingDescription }).isTrue()
  }

  @Test
  fun `unlabeled interactive node retains role and state in legend without duplication`() {
    var elements: Set<AccessibilityElement>? = null
    paparazzi.snapshot {
      val root = LocalView.current as ViewRootForTest
      SemanticsLayout(
        Modifier
          .drawWithContent {
            drawContent()
            elements = collector.collect((root.view.parent as? View) ?: root.view, null)
          }
          .semantics {
            role = Role.Checkbox
            toggleableState = ToggleableState.On
            stateDescription = "Unavailable"
          }
      )
    }

    val collected = requireNotNull(elements)
    assertThat(collected).hasSize(1)
    val element = collected.first()
    assertThat(element.isMissingDescription).isTrue()
    assertThat(element.legendText)
      .isEqualTo("<missing-description>, Unavailable, <toggleable>: checked, Checkbox")
  }

  @Composable
  private fun SemanticsLayout(modifier: Modifier = Modifier, content: @Composable () -> Unit = {}) {
    Layout(content = content, modifier = modifier) { measurables, constraints ->
      val children = measurables.map { it.measure(constraints.copy(minWidth = 0, minHeight = 0)) }
      layout(100, 100) {
        children.forEach { it.place(0, 0) }
      }
    }
  }
}
