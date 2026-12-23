package app.cash.paparazzi.internal.layoutlib

import android.os.HandlerThread
import app.cash.paparazzi.PaparazziTestRule
import app.cash.paparazzi.getFieldReflectively
import com.android.internal.os.BackgroundThread
import com.android.internal.util.LatencyTracker
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import java.util.concurrent.TimeUnit

class BackgroundThreadSupportTest {
  @get:Rule
  val testRule = PaparazziTestRule()

  @Test
  fun handlerThreadTerminatesRightAfterStarting() {
    // This is why BackgroundThread.ensureThreadReady() can't rely on getLooper().
    val thread = HandlerThread("paparazzi-test")
    thread.start()
    thread.join(TimeUnit.SECONDS.toMillis(5))

    assertThat(thread.isAlive).isFalse()
    assertThat(thread.looper).isNull()
  }

  @Test
  fun backgroundThreadIsReady() {
    assertThat(BackgroundThread.getHandler().looper).isNotNull()
    assertThat(BackgroundThread.getExecutor()).isNotNull()
    assertThat(LatencyTracker.getInstance(testRule.paparazzi.context)).isNotNull()
  }

  @Test
  fun startAlwaysPublishesTheLooper() {
    repeat(200) {
      resetBackgroundThread()

      BackgroundThreadSupport.start()

      assertThat(BackgroundThread.getHandler().looper).isNotNull()
    }
  }

  @Test
  fun startRecoversFromALostRace() {
    synchronized(BackgroundThread::class.java) {
      resetBackgroundThread()
      // The state BackgroundThread.ensureThreadReady() leaves when the new thread terminates before
      // getLooper() is called: an instance without a Looper and no Handler.
      val terminated = BackgroundThread::class.java.getDeclaredConstructor()
        .also { it.isAccessible = true }
        .newInstance()
      terminated.start()
      terminated.join()
      BackgroundThread::class.java.getFieldReflectively("sInstance").set(null, terminated)
    }

    BackgroundThreadSupport.start()

    assertThat(BackgroundThread.getHandler().looper).isNotNull()
  }

  private fun resetBackgroundThread() {
    synchronized(BackgroundThread::class.java) {
      listOf("sInstance", "sHandler", "sHandlerExecutor").forEach {
        BackgroundThread::class.java.getFieldReflectively(it).set(null, null)
      }
    }
  }
}
