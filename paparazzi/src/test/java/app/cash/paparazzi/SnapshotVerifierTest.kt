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

import app.cash.paparazzi.internal.differs.PixelPerfect
import app.cash.paparazzi.internal.verification.VERIFICATION_FAILURE_SUFFIX
import app.cash.paparazzi.internal.verification.VerificationFailureReason
import app.cash.paparazzi.internal.verification.VerificationManifestIo
import com.google.common.truth.Truth.assertThat
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.File
import java.util.Date
import javax.imageio.ImageIO

class SnapshotVerifierTest {
  @get:Rule
  val tempDir = TemporaryFolder()

  private lateinit var snapshotDir: File
  private lateinit var failureDir: File
  private var previousFailureDir: String? = null

  @Before
  fun setUp() {
    snapshotDir = tempDir.newFolder("snapshots")
    File(snapshotDir, "images").mkdirs()
    failureDir = tempDir.newFolder("failures")
    previousFailureDir = System.getProperty("paparazzi.failures.dir")
    System.setProperty("paparazzi.failures.dir", failureDir.absolutePath)
  }

  @After
  fun tearDown() {
    if (previousFailureDir == null) {
      System.clearProperty("paparazzi.failures.dir")
    } else {
      System.setProperty("paparazzi.failures.dir", previousFailureDir!!)
    }
  }

  @Test
  fun `writes verification metadata for parameterized snapshot names with labels`() {
    val snapshot = Snapshot(
      name = "on_track",
      testName = TestName("com.myapp", "MyScreenshotTest", "screenshot[LightMode]"),
      timestamp = Date(0)
    )
    val snapshotFileName = "com.myapp_MyScreenshotTest_screenshot[LightMode]_on_track.png"
    writeImage(File(snapshotDir, "images/$snapshotFileName"), Color.RED)

    val verifier = SnapshotVerifier(
      maxPercentDifference = 0.0,
      rootDirectory = snapshotDir,
      differ = PixelPerfect
    )
    val error = assertThrows(AssertionError::class.java) {
      verifier.newFrameHandler(snapshot, frameCount = 1, fps = -1).use { handler ->
        handler.handle(solidImage(Color.BLUE))
      }
    }
    assertThat(error).hasMessageThat().contains("Images differ")

    val expected = File(snapshotDir, "images/$snapshotFileName")
    val actual = File(failureDir, snapshotFileName)
    val diff = File(failureDir, "delta-$snapshotFileName")
    val sidecar = File(failureDir, snapshotFileName.removeSuffix(".png") + VERIFICATION_FAILURE_SUFFIX)
    assertThat(actual.exists()).isTrue()
    assertThat(diff.exists()).isTrue()
    assertThat(sidecar.exists()).isTrue()
    assertThat(File(failureDir, "verification-manifest.json").exists()).isTrue()

    val failure = VerificationManifestIo.readFailure(sidecar)!!
    assertThat(failure.packageName).isEqualTo("com.myapp")
    assertThat(failure.className).isEqualTo("MyScreenshotTest")
    assertThat(failure.methodName).isEqualTo("screenshot[LightMode]")
    assertThat(failure.name).isEqualTo("on_track")
    assertThat(failure.failureReason).isEqualTo(VerificationFailureReason.IMAGE_DIFF)
    assertThat(failure.expected).isEqualTo(expected.absolutePath)
    assertThat(failure.actual).isEqualTo(actual.absolutePath)
    assertThat(failure.diff).isEqualTo(diff.absolutePath)
  }

  @Test
  fun `records missing reference failures`() {
    val snapshot = Snapshot(
      name = null,
      testName = TestName("app.cash.paparazzi", "VerifyTest", "verify"),
      timestamp = Date(0)
    )
    val snapshotFileName = "app.cash.paparazzi_VerifyTest_verify.png"

    val verifier = SnapshotVerifier(
      maxPercentDifference = 0.0,
      rootDirectory = snapshotDir,
      differ = PixelPerfect
    )
    assertThrows(AssertionError::class.java) {
      verifier.newFrameHandler(snapshot, frameCount = 1, fps = -1).use { handler ->
        handler.handle(solidImage(Color.BLUE))
      }
    }

    val sidecar = File(failureDir, snapshotFileName.removeSuffix(".png") + VERIFICATION_FAILURE_SUFFIX)
    val failure = VerificationManifestIo.readFailure(sidecar)!!
    assertThat(failure.failureReason).isEqualTo(VerificationFailureReason.MISSING_REFERENCE)
    assertThat(failure.name).isNull()
    assertThat(File(failure.expected).exists()).isFalse()
    assertThat(File(failure.actual!!).exists()).isTrue()
    assertThat(File(failure.diff).exists()).isTrue()
  }

  @Test
  fun `records size mismatch failures`() {
    val snapshot = Snapshot(
      name = null,
      testName = TestName("app.cash.paparazzi", "VerifyTest", "verify"),
      timestamp = Date(0)
    )
    val snapshotFileName = "app.cash.paparazzi_VerifyTest_verify.png"
    writeImage(File(snapshotDir, "images/$snapshotFileName"), Color.RED, width = 4, height = 4)

    val verifier = SnapshotVerifier(
      maxPercentDifference = 100.0,
      rootDirectory = snapshotDir,
      differ = PixelPerfect
    )
    assertThrows(AssertionError::class.java) {
      verifier.newFrameHandler(snapshot, frameCount = 1, fps = -1).use { handler ->
        handler.handle(solidImage(Color.RED, width = 10, height = 10))
      }
    }

    val sidecar = File(failureDir, snapshotFileName.removeSuffix(".png") + VERIFICATION_FAILURE_SUFFIX)
    val failure = VerificationManifestIo.readFailure(sidecar)!!
    assertThat(failure.failureReason).isEqualTo(VerificationFailureReason.SIZE_MISMATCH)
  }

  @Test
  fun `does not write verification metadata when snapshots match`() {
    val snapshot = Snapshot(
      name = null,
      testName = TestName("app.cash.paparazzi", "VerifyTest", "verify"),
      timestamp = Date(0)
    )
    val snapshotFileName = "app.cash.paparazzi_VerifyTest_verify.png"
    writeImage(File(snapshotDir, "images/$snapshotFileName"), Color.RED)

    val verifier = SnapshotVerifier(
      maxPercentDifference = 0.0,
      rootDirectory = snapshotDir,
      differ = PixelPerfect
    )
    verifier.newFrameHandler(snapshot, frameCount = 1, fps = -1).use { handler ->
      handler.handle(solidImage(Color.RED))
    }

    assertThat(failureDir.listFiles()?.toList().orEmpty()).isEmpty()
  }

  private fun solidImage(color: Color, width: Int = 4, height: Int = 4): BufferedImage {
    val image = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
    val graphics = image.createGraphics()
    graphics.color = color
    graphics.fillRect(0, 0, width, height)
    graphics.dispose()
    return image
  }

  private fun writeImage(file: File, color: Color, width: Int = 4, height: Int = 4) {
    file.parentFile.mkdirs()
    ImageIO.write(solidImage(color, width, height), "PNG", file)
  }
}
