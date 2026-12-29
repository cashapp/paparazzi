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
package app.cash.paparazzi.gradle

import app.cash.paparazzi.gradle.reporting.VERIFICATION_MANIFEST_FILE_NAME
import app.cash.paparazzi.gradle.reporting.VerificationManifestReader
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class VerificationManifestReaderTest {
  @get:Rule
  val tempDir = TemporaryFolder()

  @Test
  fun `loads diffs from verification metadata for parameterized labeled names`() {
    val failureDir = tempDir.newFolder("failures")
    val snapshotFileName = "com.myapp_MyScreenshotTest_screenshot[LightMode]_on_track.png"
    val diff = File(failureDir, "delta-$snapshotFileName").apply { writeBytes(byteArrayOf(1, 2, 3)) }
    File(failureDir, snapshotFileName.removeSuffix(".png") + ".verification.json").writeText(
      """
      {
        "package": "com.myapp",
        "className": "MyScreenshotTest",
        "methodName": "screenshot[LightMode]",
        "name": "on_track",
        "status": "failed",
        "failureReason": "image_diff",
        "message": "Images differ",
        "expected": "/snapshots/$snapshotFileName",
        "actual": "/failures/$snapshotFileName",
        "diff": "${diff.absolutePath.replace("\\", "\\\\")}"
      }
      """.trimIndent()
    )

    val registry = VerificationManifestReader.loadDiffRegistry(failureDir)

    assertThat(registry.keys).containsExactly("com.myapp.MyScreenshotTest" to "screenshot[LightMode]")
    assertThat(registry.getValue("com.myapp.MyScreenshotTest" to "screenshot[LightMode]").single().path)
      .isEqualTo(diff.path)
    assertThat(File(failureDir, VERIFICATION_MANIFEST_FILE_NAME).readText())
      .contains("\"methodName\": \"screenshot[LightMode]\"")
  }

  @Test
  fun `falls back to delta filename parsing when metadata is absent`() {
    val failureDir = tempDir.newFolder("failures")
    val diff = File(failureDir, "delta-app.cash.paparazzi.plugin.test_VerifyTest_verify.png")
      .apply { writeBytes(byteArrayOf(9, 9, 9)) }

    val registry = VerificationManifestReader.loadDiffRegistry(failureDir)

    assertThat(registry.keys)
      .containsExactly("app.cash.paparazzi.plugin.test.VerifyTest" to "verify")
    assertThat(registry.values.single().single().path).isEqualTo(diff.path)
  }

  @Test
  fun `filename parsing keeps underscores in the method and label segment`() {
    val parsed = VerificationManifestReader.parseDeltaFileName(
      "delta-com.myapp_MyScreenshotTest_screenshot[LightMode]_on_track.png"
    )
    assertThat(parsed).isEqualTo("com.myapp.MyScreenshotTest" to "screenshot[LightMode]_on_track")
  }
}
