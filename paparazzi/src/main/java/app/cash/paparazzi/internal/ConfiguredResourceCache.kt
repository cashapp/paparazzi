package app.cash.paparazzi.internal

import app.cash.paparazzi.internal.resources.pseudolocalizeIfNeeded
import com.android.ide.common.rendering.api.ResourceNamespace
import com.android.ide.common.resources.ResourceRepository
import com.android.ide.common.resources.ResourceValueMap
import com.android.ide.common.resources.configuration.FolderConfiguration
import com.android.ide.common.resources.getConfiguredResources
import com.android.resources.ResourceType
import com.google.common.collect.Table

// Keep a full rotation of 16 device configurations warm across sessions.
private const val CACHE_CAPACITY = 16

internal typealias ConfiguredResources = Table<ResourceNamespace, ResourceType, ResourceValueMap>

/** Caches resource selection across sessions for a single immutable repository. */
internal class ConfiguredResourceCache {
  private var repository: ResourceRepository? = null
  private val configurations =
    object : LinkedHashMap<FolderConfiguration, ConfiguredResources>(CACHE_CAPACITY, 0.75f, true) {
      override fun removeEldestEntry(eldest: MutableMap.MutableEntry<FolderConfiguration, ConfiguredResources>) =
        size > CACHE_CAPACITY
    }

  @Synchronized
  fun get(resources: ResourceRepository, configuration: FolderConfiguration): ConfiguredResources {
    if (repository !== resources) {
      configurations.clear()
      repository = resources
    }
    return configurations.getOrPut(FolderConfiguration.copyOf(configuration)) {
      resources.getConfiguredResources(configuration)
        .pseudolocalizeIfNeeded(configuration.localeQualifier)
    }
  }
}
