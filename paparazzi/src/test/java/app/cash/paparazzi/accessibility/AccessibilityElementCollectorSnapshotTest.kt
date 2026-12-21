package app.cash.paparazzi.accessibility

import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver.OnPreDrawListener
import android.view.accessibility.AccessibilityNodeInfo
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
  private var additionalRoots: List<View> = emptyList()
  private val collectingRenderExtension = CollectingAccessibilityRenderExtension(
    additionalRoots = { additionalRoots },
    onElementsCollected = { elements -> collectedElements = elements }
  )

  @get:Rule
  val paparazzi = Paparazzi(
    renderExtensions = setOf(collectingRenderExtension)
  )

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

    val firstElement = orderedElements[0]
    val secondElement = orderedElements[1]
    val thirdElement = orderedElements[2]

    assertThat(orderedElements.map { it.traversalId })
      .containsExactlyElementsIn(orderedElements.map { it.id })
      .inOrder()
    assertThat(firstElement.beforeElementId).isNull()
    assertThat(firstElement.afterElementId).isEqualTo(secondElement.traversalId)
    assertThat(secondElement.beforeElementId).isEqualTo(firstElement.traversalId)
    assertThat(secondElement.afterElementId).isEqualTo(thirdElement.traversalId)
    assertThat(thirdElement.beforeElementId).isEqualTo(secondElement.traversalId)
    assertThat(thirdElement.afterElementId).isNull()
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

  @Test
  fun `collect traverses render roots once in provided order`() {
    additionalRoots = listOf(
      FrameLayout(paparazzi.context).apply {
        addView(TextView(context).apply { text = "Window root" })
      }
    )
    val content = TextView(paparazzi.context).apply { text = "Content root" }

    paparazzi.snapshot(content)

    assertThat(collectedElements.flatMap { it.semantics.labels.orEmpty() })
      .containsExactly("Window root", "Content root")
      .inOrder()
  }
}

private class CollectingAccessibilityRenderExtension(
  private val additionalRoots: () -> List<View>,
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
          onElementsCollected(
            collector.collect(additionalRoots() + this@apply)
          )
          return true
        }
      })
    }
}
