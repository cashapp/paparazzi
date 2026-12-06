package app.cash.paparazzi

import app.cash.paparazzi.internal.differs.OffByTwo
import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.awt.Color
import java.awt.image.BufferedImage
import java.awt.image.BufferedImage.TYPE_INT_ARGB
import java.util.Date
import javax.imageio.ImageIO

class SnapshotVerifierTest {
  @get:Rule
  val tempDir = TemporaryFolder()

  @Test
  fun missingGoldenFailsForFullyTransparentImage() {
    val image = BufferedImage(2, 2, TYPE_INT_ARGB)

    assertMissingGolden(image, maxPercentDifference = 0.0)
  }

  @Test
  fun missingGoldenFailsWithPermissiveTolerance() {
    val image = BufferedImage(2, 2, TYPE_INT_ARGB)
    image.setRGB(0, 0, Color.WHITE.rgb)

    assertMissingGolden(image, maxPercentDifference = 100.0)
  }

  private fun assertMissingGolden(image: BufferedImage, maxPercentDifference: Double) {
    val snapshotRoot = tempDir.newFolder("snapshots")
    val failureDir = tempDir.newFolder("failures")
    val snapshot = Snapshot(
      name = null,
      testName = TestName("app.cash.paparazzi", "SnapshotVerifierTest", "verify"),
      timestamp = Date(0)
    )
    val fileName = snapshot.toFileName(extension = "png")
    val expected = snapshotRoot.resolve("images").resolve(fileName)
    val actual = failureDir.resolve(fileName)
    val delta = failureDir.resolve("delta-$fileName")

    val failureDirKey = "paparazzi.failures.dir"
    val previousFailureDir = System.setProperty(failureDirKey, failureDir.path)
    val failure = try {
      SnapshotVerifier(maxPercentDifference, snapshotRoot, OffByTwo).use { verifier ->
        verifier.newFrameHandler(snapshot, frameCount = 1, fps = -1).use { handler ->
          assertThrows(AssertionError::class.java) { handler.handle(image) }
        }
      }
    } finally {
      if (previousFailureDir == null) {
        System.clearProperty(failureDirKey)
      } else {
        System.setProperty(failureDirKey, previousFailureDir)
      }
    }

    assertThat(failure).hasMessageThat().contains("Missing golden image at ${expected.path}")
    assertThat(failure).hasMessageThat().contains("file://${delta.path}")
    assertThat(failure).hasMessageThat().contains("mv ${actual.absolutePath} ${expected.absolutePath}")
    assertThat(expected.exists()).isFalse()
    val actualImage = ImageIO.read(actual)
    assertThat(actualImage.getRGB(0, 0, 2, 2, null, 0, 2))
      .isEqualTo(image.getRGB(0, 0, 2, 2, null, 0, 2))
    val deltaImage = ImageIO.read(delta)
    assertThat(deltaImage.width).isEqualTo(6)
    assertThat(deltaImage.height).isEqualTo(2)
  }
}
