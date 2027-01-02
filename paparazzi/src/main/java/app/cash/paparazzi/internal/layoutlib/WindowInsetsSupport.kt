package app.cash.paparazzi.internal.layoutlib

import android.graphics.Color
import android.view.IWindow
import android.view.InsetsState
import android.view.View
import android.view.ViewGroup
import android.view.ViewRootImpl
import android.view.Window
import android.view.WindowManager
import android.view.WindowManagerGlobal
import android.view.WindowRelayoutResult
import com.android.layoutlib.bridge.impl.Layout
import java.util.IdentityHashMap

/**
 * Compatibility with Layoutlib's base window when system UI is shown.
 *
 * Layoutlib seeds its client's inset state, but BridgeWindowSession.relayout returns an empty
 * state. Real framework traversals then discard the seeded sources. This started with
 * https://android.googlesource.com/platform/frameworks/layoutlib/+/ab12e671f5d2be99a9a9a35034df5354c9c4f51d.
 * Retire this workaround once Layoutlib returns the seeded state itself, as proposed in
 * https://android-review.googlesource.com/c/platform/frameworks/layoutlib/+/4469104. A non-empty
 * upstream reply is never replaced here.
 */
internal object WindowInsetsSupport {
  // Carries the captured state from relayout's entry hook to its exit hook, which cannot share a
  // local without adding one to the instrumented method.
  private val savedInsets = IdentityHashMap<IWindow, InsetsState>()

  @JvmStatic
  fun configureBaseWindow(window: Window, content: View?) {
    if (content is Layout && content.insetsFrameProviders.isNotEmpty()) {
      // Layout already owns system-UI placement. The additional PhoneWindow must not inset the
      // snapshot content a second time. Configure it before the initial content layout.
      // Paparazzi uses simulated API 0/latest, for which Layout renders edge-to-edge. Revisit this
      // policy if Paparazzi exposes older simulated platform versions.
      window.setDecorFitsSystemWindows(false)
      // Layout owns bar drawing too. Keep the flag to avoid legacy/forced black bar backgrounds,
      // but make the extra decor's colors transparent, including on target SDK 24 and higher.
      window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
      window.clearFlags(
        WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS or
          WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION
      )
      window.statusBarColor = Color.TRANSPARENT
      window.navigationBarColor = Color.TRANSPARENT
      window.navigationBarDividerColor = Color.TRANSPARENT
      window.isStatusBarContrastEnforced = false
      window.isNavigationBarContrastEnforced = false
    }
  }

  /** Called at the start of BridgeWindowSession.relayout. */
  @JvmStatic
  fun beforeRelayout(window: IWindow, result: WindowRelayoutResult?) {
    val saved = captureInsets(window)
    if (saved == null) {
      savedInsets.remove(window)
      return
    }
    savedInsets[window] = saved
    if (result != null) {
      // ViewRootImpl reuses this output. Remove our previous copy before calling upstream, so a
      // non-empty reply on exit really was populated by upstream, not left over from our last call.
      result.insetsState.set(InsetsState(), true)
    }
  }

  /** Called at the end of BridgeWindowSession.relayout. */
  @JvmStatic
  fun restoreInsets(window: IWindow, result: WindowRelayoutResult?) {
    val saved = savedInsets.remove(window)
    if (saved != null && result != null && result.insetsState.sourceSize() == 0) {
      result.insetsState.set(saved, true)
    }
  }

  private fun captureInsets(window: IWindow): InsetsState? {
    val token = window.asBinder()
    for (view in WindowManagerGlobal.getInstance().windowViews) {
      val root = view.parent as? ViewRootImpl ?: continue
      if (root.windowToken !== token) continue
      val layout = findBaseLayout(view) ?: return null
      if (layout.insetsFrameProviders.isEmpty()) return null
      val state = root.insetsController.state
      if (state.sourceSize() == 0) return null
      // Copy before relayout replaces the client's state. Do not retain windows across sessions,
      // or apply the main window's state to a dialog/popup with a different frame.
      return InsetsState(state, true)
    }
    return null
  }

  private fun findBaseLayout(view: View): Layout? {
    if (view is Layout) return view
    if (view is ViewGroup) {
      for (index in 0 until view.childCount) {
        findBaseLayout(view.getChildAt(index))?.let { return it }
      }
    }
    return null
  }
}
