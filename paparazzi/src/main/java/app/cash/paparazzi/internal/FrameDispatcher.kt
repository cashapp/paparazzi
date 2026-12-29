package app.cash.paparazzi.internal

import android.view.Choreographer_Delegate
import android.view.View
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Delay
import kotlinx.coroutines.InternalCoroutinesApi
import kotlinx.coroutines.android.HandlerDispatcher

/** Keep initial Compose effects queued so focus listeners subscribe before an autofocus request runs. */
@OptIn(InternalCoroutinesApi::class)
internal class FrameDispatcher(
  private val root: View,
  private val handler: HandlerDispatcher
) : CoroutineDispatcher(), Delay by handler {
  private val renderThread = Thread.currentThread()
  private var dispatchingInputFrame = false

  fun doFrame(timeNanos: Long) {
    // A focused editor or a dialog taking focus needs its frame continuation before capture.
    dispatchingInputFrame = !root.hasWindowFocus() || root.findFocus()?.onCheckIsTextEditor() == true
    try {
      Choreographer_Delegate.doFrame(timeNanos)
    } finally {
      dispatchingInputFrame = false
    }
  }

  override fun isDispatchNeeded(context: CoroutineContext): Boolean =
    Thread.currentThread() !== renderThread || !dispatchingInputFrame

  override fun dispatch(context: CoroutineContext, block: Runnable) = handler.dispatch(context, block)

  override fun dispatchYield(context: CoroutineContext, block: Runnable) = handler.dispatchYield(context, block)
}
