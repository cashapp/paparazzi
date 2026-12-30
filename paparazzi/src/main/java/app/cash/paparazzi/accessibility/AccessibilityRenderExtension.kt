/*
 * Copyright (C) 2023 Square, Inc.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package app.cash.paparazzi.accessibility

import android.content.Context
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.WindowManager
import android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
import android.view.WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
import android.view.WindowManager.LayoutParams.TYPE_APPLICATION_ABOVE_SUB_PANEL
import android.view.WindowManagerGlobal
import android.widget.FrameLayout
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.platform.ViewRootForTest
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import app.cash.paparazzi.RenderExtension
import com.android.layoutlib.bridge.android.BridgeContext

/**
 * A [RenderExtension] that overlays accessibility property information on top of the rendered view.
 *
 * See [Paparazzi's accessibility documentation](https://cashapp.github.io/paparazzi/accessibility/) for usage
 * information and interpretation tips.
 */
public class AccessibilityRenderExtension : RenderExtension {
  private val accessibilityElementCollector = AccessibilityElementCollector()

  /**
   * The overlay for the elements of a sub-window - a dialog, popup or sheet - and the window it is
   * painted into. Both persist across renders: the window has to be added before the first one, and
   * the drawable is attached to it. Lazy because its [android.graphics.Paint]s need layoutlib's
   * native library, which is only loaded once a test runs.
   */
  private val windowOverlayDrawable by lazy { AccessibilityOverlayDrawable() }
  private var overlay: Overlay? = null

  override fun renderView(contentView: View): View {
    // Only a sub-window's own elements need a window of their own. layoutlib composites windows in
    // the order `getWindowViews()` returns them - window type ascending - so a window typed above
    // every sub-window is drawn above every sub-window, which is where those highlights belong. The
    // base window's elements need no window at all; see `foreground` below.
    val overlay = installOverlayWindow(contentView.context)

    return FrameLayout(contentView.context).apply {
      layoutParams = ViewGroup.LayoutParams(MATCH_PARENT, MATCH_PARENT)

      // The base window's own foreground is drawn after its content and before layoutlib
      // composites any sub-window, which is exactly where a base element's highlight belongs.
      val baseOverlayDrawable = AccessibilityOverlayDrawable()
      foreground = baseOverlayDrawable

      addView(contentView, MATCH_PARENT, MATCH_PARENT)

      // Refresh window bounds on every layout pass, but register the pre-draw collection only once.
      var windowManagerRootView: ViewGroup? = null
      var collectsOnPreDraw = false
      viewTreeObserver.addOnGlobalLayoutListener {
        val views = contentView.context.getWindowViews()
        val baseRoot = if (contentView.isAttachedToWindow) contentView.rootView else null
        if (baseRoot != null) overlay.resize(baseRoot.width, baseRoot.height)
        windowManagerRootView = views.lastOrNull {
          baseRoot != null && it !== baseRoot && it !== overlay.window && it.isVisible
        } as ViewGroup?

        if (collectsOnPreDraw) return@addOnGlobalLayoutListener
        collectsOnPreDraw = true

        // Collect on every pre-draw so the last pass before capture wins. Until 6551ba39cf
        // layoutlib dispatched pre-draw from inside the draw, so a draw-time transform, a Compose
        // `graphicsLayer` set from a `SideEffect`, was already applied when bounds were read.
        // `ViewRootImpl` now dispatches during the traversal, which is earlier. Collecting on each
        // pass also covers a sub-window whose frame is unresolved on the first one.
        viewTreeObserver.addOnPreDrawListener {
          // Compose measures and places its content lazily, from `dispatchDraw`, which runs after
          // pre-draw. Content positioned from its own layout, such as padding derived from
          // `onGloballyPositioned`, would otherwise be collected one layout behind what is drawn.
          windowManagerRootView?.measureAndLayoutCompose()
          measureAndLayoutCompose()
          val windowElements = windowManagerRootView?.let {
            accessibilityElementCollector.collect(rootView = it, windowManagerRootView = null)
          } ?: emptySet()
          val baseElements = accessibilityElementCollector.collect(
            rootView = this@apply,
            windowManagerRootView = null
          )
          windowOverlayDrawable.updateElements(windowElements)
          baseOverlayDrawable.updateElements(baseElements)
          // The legend lists every element, in the order the two-root collection produced them.
          overlay.details.updateElements(windowElements + baseElements)
          true
        }
      }
    }
  }

  /** Runs the pending measure and layout of every attached Compose root in this hierarchy. */
  private fun View.measureAndLayoutCompose() {
    if (this is ViewRootForTest && isAttachedToWindow) {
      // Since layoutlib split the callback queues (44036548d5), a state change during placement,
      // such as a lazy list scroll, can still be waiting to notify Compose to remeasure at pre-draw.
      Snapshot.sendApplyNotifications()
      measureAndLayoutForTest()
    }
    if (this is ViewGroup) {
      for (i in 0 until childCount) {
        getChildAt(i).measureAndLayoutCompose()
      }
    }
  }

  /**
   * Returns an overlay window, adding it if the current render session does not have it yet.
   *
   * It has to be added before the first render: the renderer captures the window list up front, so
   * a window added during a layout pass would be missing from the frame that pass belongs to.
   */
  private fun installOverlayWindow(context: Context): Overlay {
    overlay?.let { if (it.window.isAttachedToWindow) return it }

    val details = AccessibilityOverlayDetailsView(context)
    val window = FrameLayout(context).apply {
      // A foreground both opts a ViewGroup back into drawing itself and is painted after its
      // children, which is all the highlight drawable needs.
      foreground = windowOverlayDrawable
      // Only the overlay spans the wider output. Keep highlights in device coordinates and
      // draw the legend alongside the app, above any dialog scrim.
      addView(details, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT, Gravity.RIGHT))
    }
    val layoutParams = WindowManager.LayoutParams(
      MATCH_PARENT,
      MATCH_PARENT,
      TYPE_APPLICATION_ABOVE_SUB_PANEL,
      FLAG_NOT_TOUCHABLE or FLAG_NOT_FOCUSABLE,
      PixelFormat.TRANSLUCENT
    ).apply {
      // Full-canvas and at the origin, so the overlay shares the coordinate space the element
      // bounds are collected in and nothing is clipped away.
      gravity = Gravity.TOP or Gravity.START
      x = 0
      y = 0
    }
    context.getSystemService(WindowManager::class.java).addView(window, layoutParams)
    return Overlay(window, details).also { overlay = it }
  }

  /** The overlay window and the legend it hosts, created and cached as a unit. */
  private class Overlay(
    val window: FrameLayout,
    val details: AccessibilityOverlayDetailsView
  ) {
    // In expanding modes the app window can grow beyond the display on either axis.
    // Match the output buffer and reserve its right half for the legend.
    fun resize(appWidth: Int, appHeight: Int) {
      val params = window.layoutParams as WindowManager.LayoutParams
      if (params.width == appWidth * 2 && params.height == appHeight) return

      details.updateLayoutParams { width = appWidth }
      params.width = appWidth * 2
      params.height = appHeight
      window.context.getSystemService(WindowManager::class.java).updateViewLayout(window, params)
    }
  }

  /**
   * The window root views belonging to this render session, sorted by window type, which is the
   * order layoutlib composites them in.
   */
  private fun Context.getWindowViews(): List<View> {
    val session = BridgeContext.getBaseContext(this)
    return WindowManagerGlobal.getInstance()
      .windowViews
      .filter { BridgeContext.getBaseContext(it.context) == session }
      .sortedBy { (it.layoutParams as? WindowManager.LayoutParams)?.type ?: Int.MIN_VALUE }
  }
}
