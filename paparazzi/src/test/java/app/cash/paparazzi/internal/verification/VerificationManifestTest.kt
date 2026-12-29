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
package app.cash.paparazzi.internal.verification

import app.cash.paparazzi.Snapshot
import app.cash.paparazzi.TestName
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.Date
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class VerificationManifestTest {
  @get:Rule
  val tempDir = TemporaryFolder()

  @Test
  fun `serializes structured test identity and image paths`() {
    val failure = VerificationFailure(
      packageName = "com.myapp",
      className = "MyScreenshotTest",
      methodName = "screenshot[LightMode]",
      name = "on_track",
      failureReason = VerificationFailureReason.IMAGE_DIFF,
      message = "Images differ (by 12.000000%)",
      expected = "/snapshots/images/com.myapp_MyScreenshotTest_screenshot[LightMode]_on_track.png",
      actual = "/failures/com.myapp_MyScreenshotTest_screenshot[LightMode]_on_track.png",
      diff = "/failures/delta-com.myapp_MyScreenshotTest_screenshot[LightMode]_on_track.png"
    )

    val failureDir = tempDir.newFolder("failures")
    VerificationManifestIo.writeFailure(
      failureDir = failureDir,
      snapshotFileName = "com.myapp_MyScreenshotTest_screenshot[LightMode]_on_track.png",
      failure = failure
    )

    val sidecar = File(
      failureDir,
      "com.myapp_MyScreenshotTest_screenshot[LightMode]_on_track.verification.json"
    )
    assertThat(sidecar.exists()).isTrue()
    assertThat(sidecar.readText()).contains("\"package\": \"com.myapp\"")
    assertThat(sidecar.readText()).contains("\"methodName\": \"screenshot[LightMode]\"")
    assertThat(sidecar.readText()).contains("\"name\": \"on_track\"")
    assertThat(sidecar.readText()).contains("\"failureReason\": \"image_diff\"")
    assertThat(sidecar.readText()).contains(
      "\"diff\": \"/failures/delta-com.myapp_MyScreenshotTest_screenshot[LightMode]_on_track.png\""
    )

    val restored = VerificationManifestIo.readFailure(sidecar)
    assertThat(restored).isEqualTo(failure)

    val manifestFile = File(failureDir, VERIFICATION_MANIFEST_FILE_NAME)
    val manifest = VerificationManifestIo.readManifest(manifestFile)
    assertThat(manifest).isEqualTo(VerificationManifest(failures = listOf(failure)))
  }

  @Test
  fun `builds failure metadata from snapshot identity`() {
    val snapshot = Snapshot(
      name = "on_track",
      testName = TestName("com.myapp", "MyScreenshotTest", "screenshot[LightMode]"),
      timestamp = Date(0)
    )
    val expected = File("/tmp/expected.png")
    val actual = tempDir.newFile("actual.png")
    val diff = tempDir.newFile("delta.png")

    val failure = VerificationManifestIo.failureFromSnapshot(
      snapshot = snapshot,
      failureReason = VerificationFailureReason.MISSING_REFERENCE,
      message = "missing",
      expected = expected,
      actual = actual,
      diff = diff
    )

    assertThat(failure.packageName).isEqualTo("com.myapp")
    assertThat(failure.className).isEqualTo("MyScreenshotTest")
    assertThat(failure.methodName).isEqualTo("screenshot[LightMode]")
    assertThat(failure.name).isEqualTo("on_track")
    assertThat(failure.fullyQualifiedClassName).isEqualTo("com.myapp.MyScreenshotTest")
    assertThat(failure.expected).isEqualTo(expected.absolutePath)
    assertThat(failure.actual).isEqualTo(actual.absolutePath)
    assertThat(failure.diff).isEqualTo(diff.absolutePath)
  }

  @Test
  fun `aggregates concurrent failure writes without dropping entries`() {
    val failureDir = tempDir.newFolder("failures")
    val executor = Executors.newFixedThreadPool(4)
    try {
      val futures = (0 until 8).map { index ->
        executor.submit {
          val snapshotFileName = "com.myapp_MyScreenshotTest_screenshot[$index].png"
          VerificationManifestIo.writeFailure(
            failureDir = failureDir,
            snapshotFileName = snapshotFileName,
            failure = VerificationFailure(
              packageName = "com.myapp",
              className = "MyScreenshotTest",
              methodName = "screenshot[$index]",
              failureReason = VerificationFailureReason.IMAGE_DIFF,
              message = "Images differ",
              expected = "/snapshots/$snapshotFileName",
              actual = "/failures/$snapshotFileName",
              diff = "/failures/delta-$snapshotFileName"
            )
          )
        }
      }
      futures.forEach { it.get(10, TimeUnit.SECONDS) }
    } finally {
      executor.shutdownNow()
    }

    val manifest = VerificationManifestIo.readManifest(File(failureDir, VERIFICATION_MANIFEST_FILE_NAME))!!
    assertThat(manifest.failures).hasSize(8)
    assertThat(manifest.failures.map { it.methodName })
      .containsExactlyElementsIn(
        (0 until 8).map { "screenshot[$it]" }
      )
  }
}
