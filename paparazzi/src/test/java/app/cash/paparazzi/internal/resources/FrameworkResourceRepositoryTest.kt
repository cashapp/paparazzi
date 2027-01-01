package app.cash.paparazzi.internal.resources

import com.android.ide.common.rendering.api.ArrayResourceValue
import com.android.ide.common.rendering.api.AttrResourceValue
import com.android.ide.common.rendering.api.AttributeFormat.ENUM
import com.android.ide.common.rendering.api.PluralsResourceValue
import com.android.ide.common.rendering.api.ResourceNamespace
import com.android.ide.common.rendering.api.StyleResourceValue
import com.android.ide.common.rendering.api.StyleableResourceValue
import com.android.ide.common.resources.ResourceItemWithVisibility
import com.android.ide.common.resources.ResourceRepository
import com.android.resources.ResourceType
import com.android.resources.ResourceType.ATTR
import com.android.resources.ResourceType.ID
import com.android.resources.ResourceVisibility
import com.android.resources.ResourceVisibility.PRIVATE
import com.android.resources.ResourceVisibility.PUBLIC
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import kotlin.io.path.invariantSeparatorsPathString

class FrameworkResourceRepositoryTest {
  @get:Rule
  val temporaryFolder = TemporaryFolder()

  @Test
  fun fullLoading() {
    for (languages in listOf(setOf(), setOf("fr", "de"), null)) {
      val repository = FrameworkResourceRepository.create(
        resourceDirectoryOrFile = resourceDirectory,
        languagesToLoad = languages,
        useCompiled9Patches = false
      )

      checkLanguages(repository, languages)
      checkContents(repository)
    }
  }

  @Test
  fun incrementalLoading() {
    val withFrench = FrameworkResourceRepository.create(
      resourceDirectoryOrFile = resourceDirectory,
      languagesToLoad = setOf("fr"),
      useCompiled9Patches = false
    )
    checkLanguages(withFrench, setOf("fr"))
    checkContents(withFrench)

    val withFrenchAndGerman = withFrench.loadMissingLanguages(setOf("de"))
    checkLanguages(withFrenchAndGerman, setOf("fr", "de"))
    checkContents(withFrenchAndGerman)
  }

  @Test
  fun loadsPrecompiledTablesNextToTheResDirectory() {
    // Only the tables, beside an empty res directory: every resource has to come from them.
    val root = temporaryFolder.newFolder().toPath()
    Files.createDirectory(root.resolve("res"))
    for (table in listOf("resources.bin", "resources_fr.bin")) {
      Files.copy(resourceDirectory.resolveSibling(table), root.resolve(table))
    }

    val repository = FrameworkResourceRepository.create(
      resourceDirectoryOrFile = root.resolve("res"),
      languagesToLoad = setOf("fr"),
      useCompiled9Patches = false
    )

    checkLanguages(repository, setOf("fr"))
    checkContents(repository)
    assertThat(repository.getResourceUrl("drawable-hdpi/ic_info.png"))
      .isEqualTo("${root.resolve("res").invariantSeparatorsPathString}/drawable-hdpi/ic_info.png")
  }

  @Test
  fun precompiledTablesMatchTheResDirectory() {
    val parsed = FrameworkResourceRepository.create(resourceDirectory, emptySet(), false, usePrecompiledTables = false)
    val fromTables = FrameworkResourceRepository.create(resourceDirectory, emptySet(), false)

    for (type in ResourceType.values()) {
      val expected = parsed.describe(type)
      val actual = fromTables.describe(type)
      // Arrays and plurals keep no raw XML in the tables, so text that the tables store with its
      // <xliff:g> placeholders filled in can't be rebuilt. Apps can't reach private framework
      // resources, so those may differ; a public one failing here needs real handling.
      val differing = ((expected - actual.toSet()) + (actual - expected.toSet())).map {
        it.substringBefore(' ')
      }.toSet()
      assertWithMessage("$type resources that differ and are reachable by apps")
        .that(differing.filter { type !in TEXT_TEMPLATE_TYPES || fromTables.visibility(type, it) != PRIVATE })
        .isEmpty()
      assertWithMessage("$type resources")
        .that(actual.filter { it.substringBefore(' ') !in differing })
        .containsExactlyElementsIn(expected.filter { it.substringBefore(' ') !in differing })
    }
  }

  private fun ResourceRepository.visibility(type: ResourceType, name: String) =
    (getResources(ResourceNamespace.ANDROID, type, name).single() as ResourceItemWithVisibility).visibility

  @Test
  @Suppress("ktlint:standard:max-line-length")
  fun useCompiled9Patches() {
    val repository = FrameworkResourceRepository.create(
      resourceDirectoryOrFile = resourceDirectory,
      languagesToLoad = emptySet(),
      useCompiled9Patches = true
    )

    val resourceUrl = repository.getResourceUrl("drawable-hdpi/textfield_search_activated_mtrl_alpha.9.png")
    assertThat(resourceUrl).isEqualTo("${resourceDirectory.invariantSeparatorsPathString}/drawable-hdpi/textfield_search_activated_mtrl_alpha.compiled.9.png")
  }

  @Test
  @Suppress("ktlint:standard:max-line-length")
  fun notUseCompiled9Patches() {
    val repository = FrameworkResourceRepository.create(
      resourceDirectoryOrFile = resourceDirectory,
      languagesToLoad = emptySet(),
      useCompiled9Patches = false
    )

    val resourceUrl = repository.getResourceUrl("drawable-hdpi/textfield_search_activated_mtrl_alpha.9.png")
    assertThat(resourceUrl).isEqualTo("${resourceDirectory.invariantSeparatorsPathString}/drawable-hdpi/textfield_search_activated_mtrl_alpha.9.png")
  }

  /**
   * Everything layoutlib reads from each resource. Visibility is left out: the XML loader never
   * reads public.xml, so only the tables know which framework resources are public.
   */
  private fun ResourceRepository.describe(type: ResourceType): List<String> =
    getResources(ResourceNamespace.ANDROID, type).values().map { item ->
      val value = item.resourceValue
      val contents = when (value) {
        is ArrayResourceValue -> (0 until value.elementCount).map { value.getElement(it) }
        is PluralsResourceValue -> (0 until value.pluralsCount).map { "${value.getQuantity(it)}=${value.getValue(it)}" }
        is StyleResourceValue -> listOf(value.parentStyleName) +
          value.definedItems.map { "${it.attrName}=${it.value}" }.sorted()
        is StyleableResourceValue -> value.allAttributes.map { it.name }
        is AttrResourceValue -> listOf(value.formats.toString(), value.attributeValues.toString())
        else -> listOf(value.value, value.rawXmlValue)
      }
      "${item.name} ${item.configuration.qualifierString} $contents"
    }

  private val resourceDirectory: Path =
    Paths.get(System.getProperty("paparazzi.layoutlib.resources.root"), "res")

  companion object {
    private val TEXT_TEMPLATE_TYPES = setOf(ResourceType.ARRAY, ResourceType.PLURALS)
    private fun checkLanguages(repository: FrameworkResourceRepository, languages: Set<String>?) {
      if (languages == null) {
        assertThat(repository.languageGroups.size).isAtLeast(75)
      } else {
        assertThat(repository.languageGroups).isEqualTo(languages.union(setOf("")))
      }
    }
  }

  private fun checkContents(repository: ResourceRepository) {
    checkPublicResources(repository)
    checkAttributes(repository)
    checkIdResources(repository)
  }

  private fun checkPublicResources(repository: ResourceRepository) {
    val resourceItems = repository.allResources
    assertWithMessage("Too few resources: ${resourceItems.size}").that(resourceItems.size)
      .isAtLeast(10000)
    for (item in resourceItems) {
      assertThat(item.namespace).isEqualTo(ResourceNamespace.ANDROID)
    }
    val expectations = mapOf(
      ResourceType.STYLE to 700,
      ResourceType.ATTR to 1200,
      ResourceType.DRAWABLE to 600,
      ResourceType.ID to 60,
      ResourceType.LAYOUT to 20
    )
    for (type in ResourceType.values()) {
      val publicItems = repository.getPublicResources(ResourceNamespace.ANDROID, type)
      val minExpected = expectations[type]
      if (minExpected != null) {
        assertWithMessage("Too few public resources of type " + type.getName()).that(publicItems.size)
          .isAtLeast(minExpected)
      }
    }

    // Not mentioned in public.xml.
    assertVisibility(repository, ResourceType.STRING, "byteShort", PRIVATE)
    // Defined at top level.
    assertVisibility(repository, ResourceType.STYLE, "Widget.DeviceDefault.Button.Colored", PUBLIC)
    // Defined inside a <public-group>.
    assertVisibility(repository, ResourceType.ATTR, "packageType", PUBLIC)
    // Due to the @hide comment
    assertVisibility(repository, ResourceType.DRAWABLE, "ic_info", PRIVATE)
    // Due to the naming convention
    assertVisibility(repository, ResourceType.ATTR, "__removed2", PRIVATE)
  }

  private fun assertVisibility(
    repository: ResourceRepository,
    type: ResourceType,
    name: String,
    visibility: ResourceVisibility
  ) {
    val resources = repository.getResources(ResourceNamespace.ANDROID, type, name)
    assertThat(resources).isNotEmpty()
    assertThat((resources[0] as ResourceItemWithVisibility).visibility).isEqualTo(visibility)
  }

  private fun checkAttributes(repository: ResourceRepository) {
    // `typeface` is declared first at top-level and later referenced from within `<declare-styleable>`.
    // Make sure the later reference doesn't shadow the original definition.
    var attrValue = getAttrValue(repository, "typeface")
    assertThat(attrValue).isNotNull()
    assertThat(attrValue.formats).containsExactly(ENUM)
    assertThat(attrValue.description).isEqualTo("Default text typeface.")
    assertThat(attrValue.groupName).isEqualTo("Other non-theme attributes")
    var valueMap = attrValue.attributeValues
    assertThat(valueMap.size).isEqualTo(4)
    assertThat(valueMap).containsEntry("monospace", 3)
    assertThat(attrValue.getValueDescription("monospace")).isNull()

    // `appCategory` is defined only in attr_manifest.xml.
    attrValue = getAttrValue(repository, "appCategory")
    assertThat(attrValue).isNotNull()
    assertThat(attrValue.formats).containsExactly(ENUM)
    assertThat(attrValue.description).startsWith("Declare the category of this app")
    assertThat(attrValue.groupName).isNull()
    valueMap = attrValue.attributeValues
    assertThat(valueMap.size).isAtLeast(7)
    assertThat(valueMap).containsEntry("maps", 6)
    assertThat(attrValue.getValueDescription("maps")).contains("navigation")
  }

  private fun getAttrValue(repository: ResourceRepository, attrName: String): AttrResourceValue {
    val attrItem = repository.getResources(ResourceNamespace.ANDROID, ATTR, attrName)[0]
    return attrItem.resourceValue as AttrResourceValue
  }

  private fun checkIdResources(repository: ResourceRepository) {
    var items = repository.getResources(ResourceNamespace.ANDROID, ID, "mode_normal")
    items = items.filter { it.configuration.isDefault }
    assertThat(items).hasSize(1)

    // Check that ID resources defined using @+id syntax in layout XML files are present in the repository.
    // The following ID resource is defined by android:id="@+id/radio_power" in layout/power_dialog.xml.
    items = repository.getResources(ResourceNamespace.ANDROID, ID, "radio_power")
    assertThat(items).hasSize(1)
  }
}
