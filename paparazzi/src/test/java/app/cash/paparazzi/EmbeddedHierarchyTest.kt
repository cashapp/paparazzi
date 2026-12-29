package app.cash.paparazzi

import android.view.View
import app.cash.paparazzi.internal.apng.ApngReader
import app.cash.paparazzi.internal.apng.ApngWriter
import app.cash.paparazzi.internal.apng.PngHierarchy
import com.google.common.truth.Truth.assertThat
import okio.FileSystem
import okio.Path.Companion.toOkioPath
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.awt.image.BufferedImage
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.util.Date

class EmbeddedHierarchyTest {
  @get:Rule val temp = TemporaryFolder()

  private val testName = TestName("example", "Checkout", "pay")
  private val snapshot = Snapshot(null, testName, Date())
  private val image = BufferedImage(8, 8, BufferedImage.TYPE_INT_ARGB)
  private val golden get() = File(temp.root, "images/${snapshot.toFileName(extension = "png")}")
  private val actual get() = File(temp.root, "failures/${golden.name}")

  @Test
  fun labelOnlyChangeRecordsAndVerifiesWithoutSidecars() =
    withProperties {
      val report = temp.newFolder("report")
      val writer = HtmlReportWriter(
        rootDirectory = report, snapshotRootDirectory = temp.root, maxPercentDifference = 0.0
      )
      val paparazzi = Paparazzi(snapshotHandler = writer)
      paparazzi.setup(testName)
      try {
        val view = View(paparazzi.context).apply {
          setBackgroundColor(0xff00aa44.toInt())
          contentDescription = "Payer 👋"
        }
        paparazzi.snapshot(view)
        val original = golden.readBytes()
        val json = PngHierarchy.read(golden)!!
        assertThat(json).contains("Payer 👋")
        val pixels = ApngReader(FileSystem.SYSTEM.openReadOnly(golden.toOkioPath())).use { it.readNextFrame()!! }
        verify(pixels, json)
        view.contentDescription = "Confirm"
        paparazzi.snapshot(view)
        val updated = PngHierarchy.read(golden)!!
        assertThat(updated).contains("Confirm")
        assertThat(golden.readBytes()).isNotEqualTo(original)
        assertThat(File(report, "images").listFiles()!!).hasLength(2)
        assertThat(temp.root.walk().any { it.extension == "json" }).isFalse()
        val failure = assertThrows(AssertionError::class.java) { verify(pixels, json) }
        assertThat(failure).hasMessageThat().contains("Accessibility hierarchy differs")
        assertThat(PngHierarchy.read(actual)).isEqualTo(json)
        assertThat(File(actual.parent, "delta-${actual.name}").exists()).isFalse()
      } finally {
        paparazzi.teardown()
      }
    }

  @Test
  fun oldGoldenNeedsRecordingOnlyWhenEnabled() =
    withProperties {
      record(null)
      val original = golden.readBytes()
      assertThat(PngHierarchy.read(golden)).isNull()
      verify(image, null)
      val failure = assertThrows(AssertionError::class.java) { verify(image, "{}") }
      assertThat(failure).hasMessageThat().contains("Missing embedded")
      record("{}")
      verify(image, "{ }")
      val embedded = golden.readBytes()
      val chunkSize = embedded.size - original.size
      assertThat(embedded.copyOfRange(33 + chunkSize, embedded.size)).isEqualTo(original.copyOfRange(33, original.size))
      ApngReader(FileSystem.SYSTEM.openReadOnly(golden.toOkioPath())).use {
        assertThat(it.readNextFrame()!!.width).isEqualTo(image.width)
      }
      embedded[33 + chunkSize - 1]++
      golden.writeBytes(embedded)
      assertThrows(IOException::class.java) { PngHierarchy.read(golden) }
      val corrupt = assertThrows(AssertionError::class.java) { verify(image, "{}") }
      assertThat(corrupt).hasMessageThat().contains("Invalid embedded accessibility hierarchy")
    }

  @Test
  fun verificationIgnoresObjectKeyOrderButPreservesTraversalAndDuplicates() =
    withProperties {
      val goldenJson = """{"schemaVersion":1,"labels":["Pay","Pay","Cancel"]}"""
      record(goldenJson)
      verify(image, goldenJson)
      verify(image, """{"labels":["Pay","Pay","Cancel"],"schemaVersion":1}""")
      assertThrows(AssertionError::class.java) {
        verify(image, """{"schemaVersion":1,"labels":["Cancel","Pay","Pay"]}""")
      }
      assertThrows(AssertionError::class.java) {
        verify(image, """{"schemaVersion":1,"labels":["Pay","Cancel"]}""")
      }
    }

  @Test
  fun lateAndDuplicateTextChunksUseTheFullMetadataScan() =
    withProperties {
      record("{}")
      val bytes = golden.readBytes()
      val textStart = 33 // Signature and IHDR.
      val dataStart = textStart + ByteBuffer.wrap(bytes).getInt(textStart) + 12
      val end = bytes.size - 12 // IEND.
      val text = bytes.copyOfRange(textStart, dataStart)
      val tail = text + bytes.copyOfRange(end, bytes.size)
      golden.writeBytes(bytes.copyOf(textStart) + bytes.copyOfRange(dataStart, end) + tail)
      verify(image, "{}")

      golden.writeBytes(bytes.copyOf(end) + tail)
      val duplicate = assertThrows(AssertionError::class.java) { verify(image, "{}") }
      assertThat(duplicate).hasCauseThat().hasMessageThat().contains("Duplicate accessibility hierarchy")
    }

  @Test
  fun combinedFailureKeepsThePixelDeltaAndTheActualHierarchy() =
    withProperties {
      record("[1,2]")
      image.setRGB(1, 1, -1)
      val failure = assertThrows(AssertionError::class.java) { verify(image, "[2,1]") }
      assertThat(failure).hasMessageThat().contains("Images differ")
      assertThat(failure.suppressed.single()).hasMessageThat().contains("Accessibility hierarchy differs")
      assertThat(PngHierarchy.read(actual)).isEqualTo("[2,1]")
      assertThat(File(actual.parent, "delta-${actual.name}").exists()).isTrue()
    }

  @Test
  fun missingTransparentGoldenStillFails() =
    withProperties {
      val failure = assertThrows(AssertionError::class.java) { verify(image, "{}") }
      assertThat(failure).hasMessageThat().contains("Missing snapshot")
      assertThat(PngHierarchy.read(actual)).isEqualTo("{}")
    }

  @Test
  fun oversizedHierarchyIsRejected() {
    assertThrows(IllegalArgumentException::class.java) {
      ApngWriter(temp.newFile().toOkioPath(), -1).use { it.writeImage(image, "x".repeat(1024 * 1024 + 1)) }
    }
  }

  private fun record(json: String?) {
    HtmlReportWriter(
      rootDirectory = temp.newFolder(), snapshotRootDirectory = temp.root, maxPercentDifference = 0.0
    ).use {
      (it.newFrameHandler(snapshot, 1, -1) as HierarchyFrameHandler).use { frame -> frame.handle(image, json) }
    }
  }

  private fun verify(pixels: BufferedImage, json: String?) {
    SnapshotVerifier(0.0, temp.root).use {
      (it.newFrameHandler(snapshot, 1, -1) as HierarchyFrameHandler).use { frame -> frame.handle(pixels, json) }
    }
  }

  private fun withProperties(block: () -> Unit) {
    val values = mapOf(
      "paparazzi.test.record" to "true",
      "paparazzi.test.record.overwriteOnMaxPercentDifference" to "true",
      "paparazzi.failures.dir" to temp.newFolder("failures").absolutePath,
      Flags.EMBED_ACCESSIBILITY to "true"
    )
    val previous = values.mapValues { (key, value) -> System.setProperty(key, value) }
    try {
      block()
    } finally {
      previous.forEach { (key, value) ->
        if (value == null) System.clearProperty(key) else System.setProperty(key, value)
      }
    }
  }
}
