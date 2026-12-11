package app.cash.paparazzi.internal.layoutlib

import android.content.Context
import android.view.View
import android.view.WindowManager.LayoutParams
import android.view.WindowManagerGlobal
import android.view.setPaparazziWindowFocus
import com.android.layoutlib.bridge.android.BridgeContext

/**
 * Models window focus until Paparazzi ships Layoutlib's upstream fix.
 * https://android-review.googlesource.com/c/platform/frameworks/layoutlib/+/4473455
 */
internal fun Context.updateWindowFocus(): Boolean {
  val windows = getWindowViews()
  val target = windows.lastOrNull {
    it.parent != null && it.visibility == View.VISIBLE &&
      (it.layoutParams as? LayoutParams)?.let { params ->
        params.flags and LayoutParams.FLAG_NOT_FOCUSABLE == 0
      } == true
  }

  var changed = false
  for (window in windows) {
    if (window.setPaparazziWindowFocus(window === target)) changed = true
  }
  return changed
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
