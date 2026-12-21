package app.cash.paparazzi.accessibility

import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver.OnPreDrawListener
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction
import android.view.accessibility.AccessibilityNodeInfo.CollectionInfo
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import app.cash.paparazzi.Paparazzi
import app.cash.paparazzi.RenderExtension
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import java.util.logging.Handler
import java.util.logging.LogRecord
import java.util.logging.Logger

class AccessibilityElementCollectorSnapshotTest {
  private var collectedElements: List<AccessibilityElement> = emptyList()
  private val collectingRenderExtension = CollectingAccessibilityRenderExtension { elements ->
    collectedElements = elements
  }

  @get:Rule
  val paparazzi = Paparazzi(
    renderExtensions = setOf(collectingRenderExtension)
  )

  @Test
  fun `collection preserves window order and identical elements across roots`() {
    fun window(label: String) =
      FrameLayout(paparazzi.context).apply {
        addView(TextView(context).apply { text = label })
      }

    val roots = listOf(window("Pay"), window("Dialog"), window("Pay"))
    val elements = AccessibilityElementCollector().collect(roots)

    assertThat(elements.map { it.legendText }).containsExactly("Pay", "Dialog", "Pay").inOrder()
    assertThat(elements.first()).isEqualTo(elements.last())
  }

  @Test
  fun `an unlabeled click is retained without adding text to the legend`() {
    val view = TextView(paparazzi.context).apply {
      text = "Pay"
      setOnClickListener {}
    }

    paparazzi.snapshot(view)

    val element = collectedElements.single { it.semantics.labels == listOf("Pay") }
    assertThat(element.semantics.className).isEqualTo("android.widget.TextView")
    assertThat(element.semantics.onClick).isEqualTo(AccessibilitySemantics.Action(label = null))
    assertThat(element.legendText).isEqualTo("Pay")
  }

  @Test
  fun `a labeled click belongs to onClick and appears once in the view legend`() {
    val view = TextView(paparazzi.context).apply {
      text = "Pay"
      setOnClickListener {}
      accessibilityDelegate = object : View.AccessibilityDelegate() {
        override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
          super.onInitializeAccessibilityNodeInfo(host, info)
          info.addAction(AccessibilityAction(android.R.id.button1, "View receipt"))
          info.addAction(AccessibilityAction(AccessibilityAction.ACTION_CLICK.id, "Pay securely"))
        }
      }
    }

    paparazzi.snapshot(view)

    val element = collectedElements.single { it.semantics.labels == listOf("Pay") }
    assertThat(element.semantics.onClick).isEqualTo(AccessibilitySemantics.Action("Pay securely"))
    assertThat(element.semantics.customActions).containsExactly("View receipt")
    assertThat(element.legendText).isEqualTo("Pay, <on-click>: Pay securely, <custom-action>: View receipt")
  }

  @Test
  fun `collect orders view traversal elements during snapshot processing`() {
    val view = LinearLayout(paparazzi.context).apply {
      orientation = LinearLayout.VERTICAL

      val thirdTextView = TextView(context).apply {
        id = View.generateViewId()
        text = "Third"
      }

      val firstTextView = TextView(context).apply {
        id = View.generateViewId()
        text = "First"
        accessibilityTraversalBefore = thirdTextView.id
      }

      val secondTextView = TextView(context).apply {
        id = View.generateViewId()
        text = "Second"
        accessibilityTraversalBefore = thirdTextView.id
      }

      addView(thirdTextView)
      addView(firstTextView)
      addView(secondTextView)
    }

    paparazzi.snapshot(view)

    val orderedElements = collectedElements
      .filter { it.semantics.labels?.singleOrNull() in setOf("First", "Second", "Third") }

    assertThat(orderedElements).hasSize(3)
    assertThat(orderedElements.flatMap { it.semantics.labels.orEmpty() })
      .containsExactly("First", "Second", "Third")
      .inOrder()
  }

  @Test
  fun `collect skips descendants of gone and invisible view groups`() {
    val view = LinearLayout(paparazzi.context).apply {
      orientation = LinearLayout.VERTICAL

      addView(
        FrameLayout(context).apply {
          importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
          addView(
            TextView(context).apply {
              text = "Visible child"
            }
          )
        }
      )

      for ((visibility, label) in listOf(View.GONE to "Gone child", View.INVISIBLE to "Invisible child")) {
        addView(
          FrameLayout(context).apply {
            this.visibility = visibility
            addView(
              TextView(context).apply {
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
                text = label
              }
            )
          }
        )
      }
    }

    paparazzi.snapshot(view)

    val labels = collectedElements.map { it.legendText }
    assertThat(labels).contains("Visible child")
    assertThat(labels).containsNoneOf("Gone child", "Invisible child")
  }

  @Test
  fun `list membership is read from the parent without making a view its own child`() {
    val view = LinearLayout(paparazzi.context).apply {
      orientation = LinearLayout.VERTICAL
      accessibilityDelegate = object : View.AccessibilityDelegate() {
        override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
          super.onInitializeAccessibilityNodeInfo(host, info)
          info.collectionInfo = CollectionInfo(1, 1, false)
        }
      }
      addView(TextView(context).apply { text = "Item" })
    }

    val frameworkLogs = mutableListOf<String>()
    val handler = object : Handler() {
      override fun publish(record: LogRecord) {
        frameworkLogs += record.message
      }

      override fun flush() = Unit

      override fun close() = Unit
    }
    val logger = Logger.getLogger(Paparazzi::class.java.name)
    logger.addHandler(handler)
    try {
      paparazzi.snapshot(view)
    } finally {
      logger.removeHandler(handler)
    }

    assertThat(collectedElements.single { it.semantics.labels == listOf("Item") }.semantics.inList).isTrue()
    assertThat(frameworkLogs.filter { "its own child" in it }).isEmpty()
  }
}

private class CollectingAccessibilityRenderExtension(
  private val onElementsCollected: (List<AccessibilityElement>) -> Unit
) : RenderExtension {
  private val collector = AccessibilityElementCollector()

  override fun renderView(contentView: View): View =
    FrameLayout(contentView.context).apply {
      layoutParams = ViewGroup.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.MATCH_PARENT
      )
      addView(contentView)

      viewTreeObserver.addOnPreDrawListener(object : OnPreDrawListener {
        override fun onPreDraw(): Boolean {
          viewTreeObserver.removeOnPreDrawListener(this)
          onElementsCollected(collector.collect(listOf(this@apply)))
          return true
        }
      })
    }
}
