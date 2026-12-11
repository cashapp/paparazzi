package android.view

/** Set window focus before attachment so descendants see it from their first composition. */
internal fun View.setPaparazziWindowFocus(focused: Boolean): Boolean {
  val root = parent as? ViewRootImpl ?: return false
  val info = root.mAttachInfo
  if (info.mHasWindowFocus == focused) return false

  info.mHasWindowFocus = focused
  if (isAttachedToWindow) {
    dispatchWindowFocusChanged(focused)
    viewTreeObserver.dispatchOnWindowFocusChange(focused)
  }
  return true
}
