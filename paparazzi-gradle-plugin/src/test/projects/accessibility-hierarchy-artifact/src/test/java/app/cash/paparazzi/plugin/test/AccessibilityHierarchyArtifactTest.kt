package app.cash.paparazzi.plugin.test

import android.app.Dialog
import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import app.cash.paparazzi.Paparazzi
import com.android.ide.common.rendering.api.SessionParams.RenderingMode.SHRINK
import org.junit.Rule
import org.junit.Test

class AccessibilityHierarchyArtifactTest {
  @get:Rule
  val paparazzi = Paparazzi()

  @Test
  fun record() {
    val view = LinearLayout(paparazzi.context).apply {
      orientation = LinearLayout.VERTICAL
      addView(TextView(context).apply { text = "First" })
      addView(TextView(context).apply { text = "Second" })
    }

    val dialog = Dialog(paparazzi.context).apply {
      setContentView(TextView(context).apply { text = "Dialog overlay" })
      show()
    }
    try {
      paparazzi.snapshot(view, name = "accessibility")
    } finally {
      dialog.dismiss()
    }
  }

  @Test
  fun composeSemantics() {
    paparazzi.snapshot {
      Column {
        BasicText("Pay", Modifier.semantics { role = Role.Button })
        BasicText("Pay, Button")
        Box(Modifier.clickable {}) {
          BasicText("Pay")
        }
        Box(Modifier.semantics(mergeDescendants = true) {}) {
          BasicText("Pay")
          Box(
            Modifier.semantics {
              hideFromAccessibility()
              onClick { true }
            }
          )
          Box(Modifier.alpha(0f).semantics { onClick { true } })
        }
      }
    }
  }

  @Test
  fun recordSmall() {
    paparazzi.unsafeUpdateConfig(renderingMode = SHRINK)
    val side = (24 * paparazzi.context.resources.displayMetrics.density).toInt()
    val view = View(paparazzi.context).apply {
      layoutParams = ViewGroup.LayoutParams(side, side)
      contentDescription = "Icon"
      setBackgroundColor(Color.BLUE)
    }
    paparazzi.snapshot(view, name = "accessibility")
  }
}
