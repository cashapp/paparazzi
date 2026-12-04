package app.cash.paparazzi.internal.layoutlib

import android.content.Context
import android.view.View
import android.view.ViewRootImpl
import android.view.WindowManager.LayoutParams
import android.view.WindowManagerGlobal
import com.android.layoutlib.bridge.android.BridgeContext

// Layoutlib's Handler delegate only queues Runnables. ViewRootImpl.windowFocusChanged posts a
// message without a Runnable, so deliver that pending change before rendering.
private val handleWindowFocusChanged by lazy {
  ViewRootImpl::class.java.getDeclaredMethod("handleWindowFocusChanged").apply { isAccessible = true }
}

/**
 * Models window focus until Paparazzi ships Layoutlib's upstream fix.
 * https://android-review.googlesource.com/c/platform/frameworks/layoutlib/+/4473455
 */
internal fun Context.updateWindowFocus(): Boolean {
  val windows = getWindowViews()
  val target = windows.lastOrNull {
    it.isAttachedToWindow && it.visibility == View.VISIBLE &&
      (it.layoutParams as? LayoutParams)?.let { params ->
        params.flags and LayoutParams.FLAG_NOT_FOCUSABLE == 0
      } == true
  }

  val losingFocus = windows.filter { it !== target && it.hasWindowFocus() }
  losingFocus.forEach { it.setWindowFocus(false) }
  val gainingFocus = target?.takeUnless { it.hasWindowFocus() }
  gainingFocus?.setWindowFocus(true)
  return losingFocus.isNotEmpty() || gainingFocus != null
}

private fun View.setWindowFocus(focused: Boolean) {
  val root = viewRootImpl ?: return
  root.windowFocusChanged(focused)
  handleWindowFocusChanged.invoke(root)
}

/**
 * The window root views belonging to this render session, sorted by window type, which is the
 * order layoutlib composites them in.
 */
internal fun Context.getWindowViews(): List<View> {
  val session = BridgeContext.getBaseContext(this)
  return WindowManagerGlobal.getInstance()
    .windowViews
    .filter { BridgeContext.getBaseContext(it.context) == session }
    .sortedBy { (it.layoutParams as? LayoutParams)?.type ?: Int.MIN_VALUE }
}
