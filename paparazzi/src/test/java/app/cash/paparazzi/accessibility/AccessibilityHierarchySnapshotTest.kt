package app.cash.paparazzi.accessibility

import android.app.Dialog
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.FrameLayout
import android.widget.PopupWindow
import android.widget.TextView
import app.cash.paparazzi.ArtifactFrameHandler
import app.cash.paparazzi.Flags.ACCESSIBILITY_HIERARCHY_ARTIFACTS_ENABLED
import app.cash.paparazzi.Paparazzi
import app.cash.paparazzi.Snapshot
import app.cash.paparazzi.SnapshotHandler
import com.google.common.truth.Truth.assertThat
import com.squareup.moshi.Moshi
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import java.awt.image.BufferedImage

class AccessibilityHierarchySnapshotTest {
  private val handler = CapturingHandler()

  @get:Rule
  val paparazzi = Paparazzi(snapshotHandler = handler)

  @Test
  fun `snapshots only deliver images by default`() {
    paparazzi.snapshot(TextView(paparazzi.context).apply { text = "Pay" })

    assertThat(handler.images).hasSize(1)
    assertThat(handler.artifacts).isEmpty()
  }

  @Test
  fun `each still captures the currently attached windows once before the primary window`() =
    withArtifacts {
      val content = TextView(paparazzi.context).apply { text = "Primary" }
      val dialog = Dialog(paparazzi.context).apply {
        setContentView(TextView(context).apply { text = "Dialog" })
        show()
      }
      val popup = PopupWindow(
        TextView(paparazzi.context).apply { text = "Popup" },
        WRAP_CONTENT,
        WRAP_CONTENT,
        true
      ).apply {
        showAtLocation(dialog.window!!.decorView, Gravity.CENTER, 0, 0)
      }
      try {
        paparazzi.snapshot(content, "open")
      } finally {
        popup.dismiss()
        dialog.dismiss()
      }
      paparazzi.snapshot(content, "closed")

      assertThat(handler.artifacts).hasSize(2)
      assertThat(handler.artifacts.first().labels()).containsExactly("Dialog", "Popup", "Primary").inOrder()
      assertThat(handler.artifacts.last().labels()).containsExactly("Primary")
    }

  @Test
  fun `window roots are collected once regardless of child count`() =
    withArtifacts {
      val context = paparazzi.context
      val windowManager = context.getSystemService(WindowManager::class.java)
      val windows = listOf(
        View(context).apply { contentDescription = "Leaf" },
        FrameLayout(context).apply { contentDescription = "Empty" },
        FrameLayout(context).apply {
          addView(TextView(context).apply { text = "First" })
          addView(TextView(context).apply { text = "Second" })
        }
      )
      try {
        windows.forEach { windowManager.addView(it, WindowManager.LayoutParams()) }
        paparazzi.snapshot(TextView(context).apply { text = "Primary" })
      } finally {
        windows.filter { it.parent != null }.forEach(windowManager::removeViewImmediate)
      }

      assertThat(handler.artifacts.single().labels())
        .containsExactly("Leaf", "Empty", "First", "Second", "Primary").inOrder()
    }

  @Test
  fun `bounds use the render canvas and image dimensions match the downscaled screenshot`() =
    withArtifacts {
      val view = FrameLayout(paparazzi.context).apply {
        addView(
          View(context).apply { contentDescription = "Target" },
          FrameLayout.LayoutParams(201, 303).apply {
            leftMargin = 121
            topMargin = 157
          }
        )
      }
      paparazzi.snapshot(view)

      val frame = handler.artifacts.single()
      val image = handler.images.single()
      assertThat(frame["renderWidth"]).isEqualTo(1080.0)
      assertThat(frame["renderHeight"]).isEqualTo(1920.0)
      assertThat(image.height).isEqualTo(1000)
      assertThat(frame["imageWidth"]).isEqualTo(image.width.toDouble())
      assertThat(frame["imageHeight"]).isEqualTo(image.height.toDouble())
      val element = (frame["elements"] as List<*>).single() as Map<*, *>
      assertThat(element["bounds"] as Map<*, *>)
        .containsExactly("left", 121.0, "top", 157.0, "right", 322.0, "bottom", 460.0)
    }

  @Test
  fun `gifs skip artifacts even with a single frame`() =
    withArtifacts {
      val view = TextView(paparazzi.context).apply { text = "Pay" }
      paparazzi.gif(view, "single", end = 0L)
      paparazzi.gif(view, "multiple", end = 500L, fps = 4)

      assertThat(handler.images).hasSize(4)
      assertThat(handler.artifacts).isEmpty()
    }

  @Test
  fun `a pixel mismatch still delivers an empty hierarchy`() =
    withArtifacts {
      handler.imageFailure = AssertionError("pixels")

      val failure = assertThrows(AssertionError::class.java) {
        paparazzi.snapshot(FrameLayout(paparazzi.context))
      }

      assertThat(failure).isSameInstanceAs(handler.imageFailure)
      assertThat(handler.artifacts.single()["elements"] as List<*>).isEmpty()
    }

  @Test
  fun `a collection failure does not hide a pixel mismatch`() =
    withArtifacts {
      handler.imageFailure = AssertionError("pixels")
      val collectionFailure = IllegalStateException("collection")
      val view = TextView(paparazzi.context).apply {
        text = "Pay"
        accessibilityDelegate = object : View.AccessibilityDelegate() {
          override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
            throw collectionFailure
          }
        }
      }

      val failure = assertThrows(AssertionError::class.java) { paparazzi.snapshot(view) }

      assertThat(handler.images).hasSize(1)
      assertThat(failure).isSameInstanceAs(handler.imageFailure)
      assertThat(failure.suppressed.single()).isSameInstanceAs(collectionFailure)
    }

  @Test
  fun `a pixel mismatch keeps the artifact failure as a suppressed exception`() =
    withArtifacts {
      handler.imageFailure = AssertionError("pixels")
      handler.artifactFailure = AssertionError("hierarchy")

      val failure = assertThrows(AssertionError::class.java) {
        paparazzi.snapshot(TextView(paparazzi.context).apply { text = "Pay" })
      }

      assertThat(failure).isSameInstanceAs(handler.imageFailure)
      assertThat(failure.suppressed.single()).isSameInstanceAs(handler.artifactFailure)
      assertThat(handler.closed).isTrue()
    }

  private fun Map<*, *>.labels(): List<*> =
    (get("elements") as List<*>).flatMap { element ->
      val semantics = (element as Map<*, *>)["semantics"] as Map<*, *>
      semantics["labels"] as? List<*> ?: emptyList<Any>()
    }
}

class AccessibilityHierarchyRenderExtensionTest {
  private val handler = CapturingHandler()

  @get:Rule
  val paparazzi = Paparazzi(
    renderExtensions = setOf(AccessibilityRenderExtension()),
    snapshotHandler = handler
  )

  @Test
  fun `the accessibility overlay skips JSON even when enabled`() =
    withArtifacts {
      paparazzi.snapshot(TextView(paparazzi.context).apply { text = "Pay" })

      assertThat(handler.images).hasSize(1)
      assertThat(handler.artifacts).isEmpty()
    }
}

private fun withArtifacts(block: () -> Unit) {
  val key = ACCESSIBILITY_HIERARCHY_ARTIFACTS_ENABLED
  val previous = System.setProperty(key, "true")
  try {
    block()
  } finally {
    if (previous == null) System.clearProperty(key) else System.setProperty(key, previous)
  }
}

private class CapturingHandler : SnapshotHandler {
  val images = mutableListOf<BufferedImage>()
  val artifacts = mutableListOf<Map<*, *>>()
  var imageFailure: AssertionError? = null
  var artifactFailure: AssertionError? = null
  var closed = false

  override fun newFrameHandler(snapshot: Snapshot, frameCount: Int, fps: Int): SnapshotHandler.FrameHandler =
    object : SnapshotHandler.FrameHandler, ArtifactFrameHandler {
      override fun handle(image: BufferedImage) {
        images += image
        imageFailure?.let { throw it }
      }

      override fun handleJsonArtifact(name: String, content: String, failureImage: (() -> BufferedImage)?) {
        artifactFailure?.let { throw it }
        assertThat(name).isEqualTo("accessibility-hierarchy")
        val hierarchy = Moshi.Builder().build().adapter(Map::class.java).fromJson(content)!!
        assertThat(hierarchy["schemaVersion"]).isEqualTo(1.0)
        artifacts += (hierarchy["frames"] as List<*>).single() as Map<*, *>
      }

      override fun close() {
        closed = true
      }
    }

  override fun close() = Unit
}
