package app.cash.paparazzi

import app.cash.paparazzi.FileSubject.Companion.assertThat
import app.cash.paparazzi.internal.differs.PixelPerfect
import com.google.common.truth.Truth.assertThat
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.Date

class SnapshotVerifierTest {
  @get:Rule
  val root: TemporaryFolder = TemporaryFolder()

  private lateinit var goldens: File
  private lateinit var failures: File
  private var previousFailuresDirectory: String? = null
  private val snapshot = Snapshot("loading", TestName("app.cash.paparazzi", "VerifyTest", "verify"), Date(0))
  private val snapshotFile = "app.cash.paparazzi_VerifyTest_verify_loading.json"
  private val artifactName = "accessibility-hierarchy"
  private val goldenFile get() = File(goldens, "artifacts/$artifactName/$snapshotFile")
  private val actualFile get() = File(failures, "actual-$artifactName-$snapshotFile")
  private val diffFile get() = File(failures, "diff-$artifactName-$snapshotFile.txt")

  @Before
  fun setUp() {
    goldens = root.newFolder("goldens")
    failures = root.newFolder("failures")
    previousFailuresDirectory = System.setProperty("paparazzi.failures.dir", failures.absolutePath)
  }

  @After
  fun tearDown() {
    val previous = previousFailuresDirectory
    if (previous == null) {
      System.clearProperty("paparazzi.failures.dir")
    } else {
      System.setProperty("paparazzi.failures.dir", previous)
    }
  }

  @Test
  fun jsonComparisonIgnoresFormattingAndObjectKeyOrder() {
    writeGolden("""{"schemaVersion":1,"frames":[]}""")

    verify("""{ "frames": [], "schemaVersion": 1 }""")

    assertThat(failures).isEmptyDirectory()
  }

  @Test
  fun missingGoldenWritesActualAndDiff() {
    val content = """{"schemaVersion":1,"frames":[]}"""

    val error = assertThrows(AssertionError::class.java) { verify(content) }

    assertThat(error).hasMessageThat().contains("Golden artifact not found")
    assertThat(error).hasMessageThat().contains(goldenFile.path)
    assertThat(actualFile).hasContent(content)
    assertThat(diffFile.readText()).contains(content)
  }

  @Test
  fun changedArrayOrderFailsAndSuccessfulRetryRemovesDiagnostics() {
    val expected = """{"elements":[{"labels":["Pay"]},{"labels":["Cancel"]}]}"""
    val actual = """{"elements":[{"labels":["Cancel"]},{"labels":["Pay"]}]}"""
    writeGolden(expected)

    val error = assertThrows(AssertionError::class.java) { verify(actual) }

    assertThat(error).hasMessageThat().contains("Artifact mismatch")
    assertThat(actualFile).hasContent(actual)
    assertThat(diffFile.readText()).contains("Expected:\n$expected")
    assertThat(diffFile.readText()).contains("Actual:\n$actual")
    assertThat(goldenFile).hasContent(expected)

    verify(expected)

    assertThat(failures).isEmptyDirectory()
  }

  @Test
  fun trailingJsonFailsEvenWhenTheFirstValueMatches() {
    val content = """{"schemaVersion":1,"frames":[]}"""
    writeGolden("$content\n{}")

    val error = assertThrows(AssertionError::class.java) { verify(content) }

    assertThat(error).hasMessageThat().contains("Artifact mismatch")
  }

  private fun writeGolden(content: String) {
    goldenFile.parentFile.mkdirs()
    goldenFile.writeText(content)
  }

  private fun verify(content: String) {
    SnapshotVerifier(0.0, goldens, PixelPerfect).use { verifier ->
      verifier.newFrameHandler(snapshot, frameCount = 1, fps = -1).use { handler ->
        (handler as ArtifactFrameHandler).handleJsonArtifact(artifactName, content)
      }
    }
  }
}
