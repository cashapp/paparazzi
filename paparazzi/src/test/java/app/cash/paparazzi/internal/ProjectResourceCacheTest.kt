package app.cash.paparazzi.internal

import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.internal.resources.AppResourceRepository
import app.cash.paparazzi.internal.resources.FrameworkResourceRepository
import app.cash.paparazzi.internal.resources.makeAarRepositoryFromExplodedAar
import app.cash.paparazzi.internal.resources.pseudolocalizeIfNeeded
import app.cash.paparazzi.internal.resources.resolveProjectPath
import com.android.ide.common.rendering.api.ResourceNamespace
import com.android.ide.common.rendering.api.ResourceReference
import com.android.ide.common.rendering.api.ResourceValue
import com.android.ide.common.resources.configuration.FolderConfiguration
import com.android.ide.common.resources.getConfiguredResources
import com.android.resources.ResourceType
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.nio.file.Paths

class ProjectResourceCacheTest {
  @Test
  fun reusesEquivalentConfigurationsAndMatchesUncachedSelection() {
    val repository = repository()
    val cache = ConfiguredResourceCache()
    val configuration = DeviceConfig.NEXUS_5.folderConfiguration

    val cached = cache.get(repository, configuration)
    assertThat(cache.get(repository, FolderConfiguration.copyOf(configuration))).isSameInstanceAs(cached)

    val uncached = repository.getConfiguredResources(configuration).rowMap()
    assertThat(cached.rowKeySet()).isEqualTo(uncached.keys)
    for ((namespace, byType) in uncached) {
      for ((type, values) in byType) {
        assertThat(cached[namespace, type]!!.values().map { it.name })
          .containsExactlyElementsIn(values.values().map { it.name })
      }
    }
  }

  @Test
  fun keepsPseudolocalesSeparateFromOrdinaryLocales() {
    val repository = repository()
    val cache = ConfiguredResourceCache()
    val normal = DeviceConfig.NEXUS_5.copy(locale = null).folderConfiguration
    val original = cache.get(repository, normal)
    val originalValue = original.stringValue("string_name")

    for (locale in listOf("en-rXA", "ar-rXB")) {
      val configuration = DeviceConfig.NEXUS_5.copy(locale = locale).folderConfiguration
      val expected = repository.getConfiguredResources(configuration)
        .pseudolocalizeIfNeeded(configuration.localeQualifier)
      val actual = cache.get(repository, configuration)
      assertThat(actual).isNotSameInstanceAs(original)
      assertThat(actual.stringValue("string_name")).isEqualTo(expected.stringValue("string_name"))
      assertThat(actual.stringValue("string_name")).isNotEqualTo(originalValue)
    }

    assertThat(cache.get(repository, normal)).isSameInstanceAs(original)
    assertThat(original.stringValue("string_name")).isEqualTo(originalValue)
  }

  @Test
  fun builderCopiesReuseProjectAndFrameworkResourcesAcrossSixteenConfigurations() {
    val logger = PaparazziLogger()
    val builder = SessionParamsBuilder(
      layoutlibCallback = PaparazziCallback(logger, "app.cash.paparazzi", emptyList()),
      logger = logger,
      frameworkResources = FrameworkResourceRepository.create(
        resourceDirectoryOrFile = Paths.get("src/test/resources/framework/framework_res.jar"),
        languagesToLoad = emptySet(),
        useCompiled9Patches = false
      ),
      assetRepository = PaparazziAssetRepository(),
      projectResources = repository()
    ).withTheme("android:Theme.Material")
    val project = ResourceReference(ResourceNamespace.RES_AUTO, ResourceType.STRING, "string_name")
    val framework = ResourceReference(ResourceNamespace.ANDROID, ResourceType.STRING, "cancel")

    // Pseudolocalization creates new values on a miss, so identity detects a cache reset or eviction.
    fun selectStrings(width: Int): Pair<ResourceValue, ResourceValue> {
      val device = DeviceConfig.NEXUS_5.copy(screenWidth = width, locale = "en-rXA")
      val resolver = builder.copy(deviceConfig = device).build().resources
      return checkNotNull(resolver.getUnresolvedResource(project)) to
        checkNotNull(resolver.getUnresolvedResource(framework))
    }

    val firstPass = (100..115).associateWith { selectStrings(it) }
    for ((width, original) in firstPass) {
      val (projectString, frameworkString) = selectStrings(width)
      assertThat(projectString).isSameInstanceAs(original.first)
      assertThat(frameworkString).isSameInstanceAs(original.second)
    }
  }

  @Test
  fun invalidatesWhenTheRepositoryChanges() {
    val repository = repository()
    val cache = ConfiguredResourceCache()
    val configuration = DeviceConfig.NEXUS_5.folderConfiguration
    val original = cache.get(repository, configuration)

    assertThat(cache.get(repository(), configuration)).isNotSameInstanceAs(original)
    assertThat(cache.get(repository, configuration)).isNotSameInstanceAs(original)
  }

  private fun ConfiguredResources.stringValue(name: String): String? =
    get(ResourceNamespace.RES_AUTO, ResourceType.STRING)!![name]?.value

  private fun repository() =
    AppResourceRepository.create(
      localResourceDirectories = listOf(resolveProjectPath("src/test/resources/folders/res").toFile()),
      moduleResourceDirectories = emptyList(),
      libraryRepositories = listOf(makeAarRepositoryFromExplodedAar("my_aar_lib"))
    )
}
