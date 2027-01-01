package app.cash.paparazzi.internal.resources

import app.cash.paparazzi.DeviceConfig
import com.android.ide.common.rendering.api.ResourceNamespace
import com.android.ide.common.resources.getConfiguredResources
import com.android.resources.ResourceType
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.Paths

class LocalizedResourcesTest {
  @get:Rule
  val temporaryFolder = TemporaryFolder()

  @Test
  fun `loads only default language library resources up front`() {
    val resources = localizedResources(library("first"))

    assertThat(resources.loadedQualifiers()).containsExactly("", "land")
  }

  @Test
  fun `loads a language's library resources when a session asks for it`() {
    val resources = localizedResources(library("first"))

    assertThat(resources.string("greeting", locale = null)).isEqualTo("Hello first")
    assertThat(resources.string("greeting", locale = "fr")).isEqualTo("Bonjour first")
    assertThat(resources.string("greeting", locale = "fr-rCA")).isEqualTo("Allô first")
    assertThat(resources.string("greeting", locale = "de")).isEqualTo("Hallo first")
    // Without a translation the default is used, as on a device.
    assertThat(resources.string("greeting", locale = "ja")).isEqualTo("Hello first")
    assertThat(resources.loadedQualifiers()).containsExactly("", "land", "fr", "fr-rCA", "de")
  }

  @Test
  fun `earlier libraries keep precedence in every language`() {
    val resources = localizedResources(library("first"), library("second"))

    assertThat(resources.string("greeting", locale = null)).isEqualTo("Hello first")
    assertThat(resources.string("greeting", locale = "fr")).isEqualTo("Bonjour first")
  }

  @Test
  fun `library ids are loaded once across languages`() {
    val resources = localizedResources(library("first"))

    assertThat(resources.project("fr").getResources(ResourceNamespace.RES_AUTO, ResourceType.ID, "toolbar")).hasSize(1)
  }

  private fun LocalizedResources.string(name: String, locale: String?): String? {
    // A full device configuration, as a session has, so only the locale decides between folders.
    val configuration = DeviceConfig.NEXUS_5.copy(locale = locale).folderConfiguration
    return project(configuration.localeQualifier?.language)
      .getConfiguredResources(configuration)
      .row(ResourceNamespace.RES_AUTO)[ResourceType.STRING]!![name]!!.value
  }

  private fun LocalizedResources.loadedQualifiers(): Set<String> =
    loadedLibraryRepositories().flatMap { repository ->
      repository.getResources(ResourceNamespace.RES_AUTO, ResourceType.STRING).values().map {
        it.configuration.qualifierString
      }
    }.toSet()

  private fun localizedResources(vararg libraries: File): LocalizedResources =
    LocalizedResources.load(
      frameworkResourceDirectory = Paths.get(System.getProperty("paparazzi.layoutlib.resources.root"), "res"),
      libraryResourceDirectories = libraries.map { it.toPath() }
    ) { ProjectResourceRepository.create(emptyList(), emptyList()) }

  /** An exploded AAR's res directory with a string in several languages and a non-language qualifier. */
  private fun library(name: String): File {
    val res = temporaryFolder.newFolder(name, "res")
    fun strings(folder: String, greeting: String) {
      File(res, folder).apply { mkdirs() }.resolve("strings.xml").writeText(
        """<resources><string name="greeting">$greeting $name</string></resources>"""
      )
    }
    strings("values", "Hello")
    strings("values-land", "Hello landscape")
    strings("values-fr", "Bonjour")
    strings("values-fr-rCA", "Allô")
    strings("values-de", "Hallo")
    File(res.parentFile, "R.txt").writeText("int id toolbar 0x7f010000\nint string greeting 0x7f020000\n")
    return res
  }
}
