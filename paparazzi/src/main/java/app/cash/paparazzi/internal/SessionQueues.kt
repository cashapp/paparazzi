/*
 * Copyright (C) 2026 Square, Inc.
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
package app.cash.paparazzi.internal

import android.util.Pair
import android.util.SparseArray
import com.android.layoutlib.bridge.util.ChoreographerCallbacks
import com.android.layoutlib.bridge.util.HandlerMessageQueue
import java.util.LinkedList
import java.util.WeakHashMap

// Layoutlib keeps both session queues private; these read their due times, in uptime millis.

private val callbacksByType by lazy {
  ChoreographerCallbacks::class.java.getDeclaredField("mCallbacksByType").apply { isAccessible = true }
}
private val callbackDueTime by lazy {
  Class.forName("com.android.layoutlib.bridge.util.ChoreographerCallbacks\$Callback")
    .getDeclaredField("mDueTime").apply { isAccessible = true }
}
private val runnablesMap by lazy {
  HandlerMessageQueue::class.java.getDeclaredField("runnablesMap").apply { isAccessible = true }
}

/** The earliest due time of any queued animation or traversal callback. */
internal fun ChoreographerCallbacks.earliestDueMillis(): Long? {
  val byType = callbacksByType.get(this) as SparseArray<*>
  return synchronized(byType) {
    (0 until byType.size())
      .mapNotNull { (byType.valueAt(it) as List<*>).firstOrNull() }
      .minOfOrNull { callbackDueTime.getLong(it) }
  }
}

/** The earliest due time, later than [after], of any queued handler message. */
internal fun HandlerMessageQueue.earliestDueMillis(after: Long): Long? {
  val map = runnablesMap.get(this) as WeakHashMap<*, *>
  return synchronized(map) {
    map.values
      .flatMap { it as LinkedList<*> }
      .map { (it as Pair<*, *>).first as Long }
      .filter { it > after }
      .minOrNull()
  }
}
