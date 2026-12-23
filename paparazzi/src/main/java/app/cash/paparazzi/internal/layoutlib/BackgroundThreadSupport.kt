package app.cash.paparazzi.internal.layoutlib

import android.os.Handler
import android.os.HandlerExecutor
import app.cash.paparazzi.getFieldReflectively
import app.cash.paparazzi.setStaticValue
import com.android.internal.os.BackgroundThread

/**
 * Starts layoutlib's shared [BackgroundThread] without racing its termination.
 *
 * Layoutlib has no native message queue, so `Looper.loop()` returns at once and a `HandlerThread`
 * terminates right after it starts. `BackgroundThread.ensureThreadReady()` starts the thread and
 * then calls `getLooper()`, which returns `null` if the thread has already terminated. When the
 * thread wins that race, the first caller fails with a `NullPointerException`, for example
 * `LatencyTracker` when Compose shows the soft keyboard. `LatencyTracker` caches that failure in its
 * class initializer, so every later caller in the JVM fails too.
 *
 * Holding the thread's monitor across `start()` keeps it from publishing its `Looper` and
 * terminating until `getLooper()` waits on that monitor, so the `Looper` is always returned.
 */
internal object BackgroundThreadSupport {
  fun start() {
    val backgroundThreadClass = BackgroundThread::class.java
    synchronized(backgroundThreadClass) {
      val handlerField = backgroundThreadClass.getFieldReflectively("sHandler")
      if (handlerField.get(null) != null) return

      val thread = backgroundThreadClass.getDeclaredConstructor()
        .also { it.isAccessible = true }
        .newInstance()
      val looper = synchronized(thread) {
        thread.start()
        thread.looper
      }
      val handler = Handler(looper, null, false, true)

      backgroundThreadClass.getFieldReflectively("sInstance").setStaticValue(thread)
      backgroundThreadClass.getFieldReflectively("sHandlerExecutor").setStaticValue(HandlerExecutor(handler))
      handlerField.setStaticValue(handler)
    }
  }
}
