/*
 * Copyright (C) 2027 Square, Inc.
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

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class FrameworkLocaleTest {
  @Test
  fun `framework strings follow the device locale`() {
    assertThat(cancelFor(null)).isEqualTo("Cancel")
    assertThat(cancelFor("fr")).isEqualTo("Annuler")
    assertThat(cancelFor("de")).isEqualTo("Abbrechen")
    assertThat(cancelFor("ar")).isEqualTo("إلغاء")
  }

  @Test
  fun `framework strings follow locale updates`() {
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.NEXUS_5.copy(locale = "fr"))
    paparazzi.setup(TestName("app.cash.paparazzi", "FrameworkLocaleTest", "updates"))
    try {
      assertThat(paparazzi.context.getString(android.R.string.cancel)).isEqualTo("Annuler")
      paparazzi.unsafeUpdateConfig(deviceConfig = DeviceConfig.NEXUS_5.copy(locale = "de"))
      assertThat(paparazzi.context.getString(android.R.string.cancel)).isEqualTo("Abbrechen")
    } finally {
      paparazzi.teardown()
    }
  }

  private fun cancelFor(locale: String?): String {
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.NEXUS_5.copy(locale = locale))
    paparazzi.setup(TestName("app.cash.paparazzi", "FrameworkLocaleTest", "cancel"))
    try {
      return paparazzi.context.getString(android.R.string.cancel)
    } finally {
      paparazzi.teardown()
    }
  }
}
