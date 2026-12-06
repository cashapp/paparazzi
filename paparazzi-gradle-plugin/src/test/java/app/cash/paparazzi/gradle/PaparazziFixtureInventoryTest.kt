package app.cash.paparazzi.gradle

import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

class PaparazziFixtureInventoryTest {
  @Test
  fun everyFixtureHasATestAndEveryReferencedFixtureExists() {
    val fixtures = File("src/test/projects").listFiles().orEmpty()
      .filter { it.isDirectory && !it.name.startsWith(".") }
      .map { it.name }
      .toSet()
    val fixtureReference = Regex("""File\("src/test/projects/([a-z0-9-]+)(?:"|/)""")
    val references = File("src/test/java").walkTopDown()
      .filter { it.isFile && it.name.endsWith("Test.kt") }
      .flatMap { fixtureReference.findAll(it.readText()).map { match -> match.groupValues[1] } }
      .toSet()

    assertWithMessage("Fixture directories with no test reference")
      .that(fixtures - references).isEmpty()
    assertWithMessage("Test references with no fixture directory")
      .that(references - fixtures).isEmpty()
  }
}
