package app.cash.paparazzi

import android.view.View
import app.cash.paparazzi.internal.apng.ApngReader
import app.cash.paparazzi.internal.apng.PngHierarchy
import com.google.common.truth.Truth.assertThat
import okio.FileSystem
import okio.Path.Companion.toOkioPath
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.awt.image.BufferedImage
import java.io.File
import java.util.Date

class EmbeddedHierarchyTest {
  @get:Rule val temp = TemporaryFolder()

  private val snapshot = Snapshot(null, TestName("example", "Checkout", "pay"), Date())
  private val image = BufferedImage(8, 8, BufferedImage.TYPE_INT_ARGB)
  private val golden get() = File(temp.root, "images/${snapshot.toFileName(extension = "png")}")
  private val actual get() = File(temp.root, "failures/${golden.name}")
  private val delta get() = File(actual.parent, "delta-${actual.name}")
  private val report get() = File(temp.root, "report")
  private val previous = mutableMapOf<String, String?>()

  @Before
  fun setUp() {
    fun set(key: String, value: String) {
      previous[key] = System.setProperty(key, value)
    }
    set("paparazzi.test.record", "true")
    set("paparazzi.test.record.overwriteOnMaxPercentDifference", "true")
    set("paparazzi.failures.dir", temp.newFolder("failures").path)
    set(Flags.EMBED_ACCESSIBILITY, "true")
  }

  @After
  fun restoreProperties() {
    previous.forEach { (key, value) ->
      if (value == null) System.clearProperty(key) else System.setProperty(key, value)
    }
  }

  @Test
  fun labelOnlyChangeRecordsAndVerifiesWithoutSidecars() {
    val paparazzi = Paparazzi(snapshotHandler = writer())
    paparazzi.setup(snapshot.testName)
    try {
      val view = View(paparazzi.context).apply { contentDescription = "Payer 👋" }
      paparazzi.snapshot(view)
      val json = PngHierarchy.read(golden)!!
      assertThat(json).contains("Payer 👋")
      val pixels = ApngReader(FileSystem.SYSTEM.openReadOnly(golden.toOkioPath())).use { it.readNextFrame()!! }
      verify(json, pixels)

      view.contentDescription = "Confirm"
      paparazzi.snapshot(view)
      assertThat(PngHierarchy.read(golden)).contains("Confirm")
      assertThat(File(report, "images").listFiles()!!).hasLength(2)
      assertThat(temp.root.walk().any { it.extension == "json" }).isFalse()

      assertThat(verifyFails(json, pixels)).hasMessageThat().contains("Accessibility hierarchy differs")
      assertThat(PngHierarchy.read(actual)).isEqualTo(json)
      assertThat(delta.exists()).isFalse()
    } finally {
      paparazzi.teardown()
    }
  }

  @Test
  fun embeddedVerificationRequiresBothTheGoldenAndItsHierarchy() {
    // The transparent image matches the verifier's placeholder for a missing golden.
    assertThat(verifyFails("{}")).hasMessageThat().contains("Missing snapshot")
    assertThat(PngHierarchy.read(actual)).isEqualTo("{}")

    record(null)
    verify(null)
    assertThat(verifyFails("{}")).hasMessageThat().contains("Missing embedded")
    record("{}")
    verify("{}")
  }

  @Test
  fun schemaVersionChangeAloneRequiresRerecording() {
    record("""{"schemaVersion":1,"frames":[]}""")
    val updated = """{"schemaVersion":2,"frames":[]}"""

    assertThat(verifyFails(updated)).hasMessageThat().contains("Accessibility hierarchy differs")

    record(updated)
    verify(updated)
  }

  @Test
  fun verificationIgnoresFormattingButPreservesTraversalAndDuplicates() {
    record("""{"labels":["Pay","Pay","Cancel"],"role":"button"}""")
    verify("""{"role": "button", "labels": ["Pay","Pay","Cancel"]}""")
    verifyFails("""{"labels":["Cancel","Pay","Pay"],"role":"button"}""")
    verifyFails("""{"labels":["Pay","Cancel"],"role":"button"}""")
  }

  @Test
  fun readsAndValidatesHierarchyBeforeOrAfterPixels() {
    record(null)
    val plain = golden.readBytes()
    record("{}")
    val embedded = golden.readBytes()
    val start = 33 // Signature and IHDR.
    val end = start + embedded.size - plain.size
    val chunk = embedded.copyOfRange(start, end)
    assertThat(embedded.copyOf(start) + embedded.copyOfRange(end, embedded.size)).isEqualTo(plain)

    fun appendBeforeIend(png: ByteArray) {
      val iend = png.size - 12
      golden.writeBytes(png.copyOf(iend) + chunk + png.copyOfRange(iend, png.size))
    }
    appendBeforeIend(plain)
    verify("{}")
    appendBeforeIend(embedded)
    assertThat(verifyFails("{}")).hasCauseThat().hasMessageThat().contains("Duplicate accessibility hierarchy")

    embedded[end - 1]++ // Corrupt the iTXt CRC.
    golden.writeBytes(embedded)
    val failure = verifyFails("{}")
    assertThat(failure).hasMessageThat().contains("Invalid embedded accessibility hierarchy")
    assertThat(failure).hasCauseThat().hasMessageThat().contains("CRC Mismatch decoding iTXt")
  }

  @Test
  fun combinedFailureKeepsThePixelDeltaAndTheActualHierarchy() {
    record("[1,2]")
    image.setRGB(1, 1, -1)
    val failure = verifyFails("[2,1]")
    assertThat(failure).hasMessageThat().contains("Images differ")
    assertThat(failure.suppressed.single()).hasMessageThat().contains("Accessibility hierarchy differs")
    assertThat(PngHierarchy.read(actual)).isEqualTo("[2,1]")
    assertThat(delta.exists()).isTrue()
  }

  @Test
  fun oversizedHierarchyIsRejected() {
    assertThrows(IllegalArgumentException::class.java) { record("x".repeat(1024 * 1024 + 1)) }
  }

  private fun writer() =
    HtmlReportWriter(rootDirectory = report, snapshotRootDirectory = temp.root, maxPercentDifference = 0.0)

  private fun record(json: String?) = writer().handle(image, json)

  private fun verify(json: String?, pixels: BufferedImage = image) =
    SnapshotVerifier(0.0, temp.root).handle(pixels, json)

  private fun verifyFails(json: String, pixels: BufferedImage = image) =
    assertThrows(AssertionError::class.java) { verify(json, pixels) }

  private fun SnapshotHandler.handle(pixels: BufferedImage, json: String?) =
    use {
      (newFrameHandler(snapshot, 1, -1) as HierarchyFrameHandler).use { it.handle(pixels, json) }
    }
}
