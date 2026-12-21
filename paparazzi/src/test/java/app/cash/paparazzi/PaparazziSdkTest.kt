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
package app.cash.paparazzi

import android.graphics.BitmapFactory
import app.cash.paparazzi.DeviceConfig.Companion.NEXUS_4
import app.cash.paparazzi.DeviceConfig.Companion.PIXEL_3
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PaparazziSdkTest {
  @Test
  fun decodedBitmapDensityFollowsEachSession() {
    withSession(NEXUS_4) { assertBitmapDensity(NEXUS_4) }
    withSession(PIXEL_3) { assertBitmapDensity(PIXEL_3) }
  }

  @Test
  fun decodedBitmapDensityFollowsConfigChanges() {
    withSession(NEXUS_4) {
      unsafeUpdateConfig(deviceConfig = PIXEL_3)
      assertBitmapDensity(PIXEL_3)
      unsafeUpdateConfig(deviceConfig = NEXUS_4)
      assertBitmapDensity(NEXUS_4)
    }
  }

  private fun withSession(device: DeviceConfig, block: PaparazziSdk.() -> Unit) {
    val sdk = PaparazziSdk(deviceConfig = device, onNewFrame = {})
    sdk.setup()
    sdk.prepare()
    try {
      sdk.block()
    } finally {
      sdk.teardown()
    }
  }

  private fun assertBitmapDensity(device: DeviceConfig) {
    val bitmap = javaClass.getResourceAsStream("/square.png")!!.use { BitmapFactory.decodeStream(it)!! }
    assertThat(bitmap.density).isEqualTo(device.density.dpiValue)
  }
}
