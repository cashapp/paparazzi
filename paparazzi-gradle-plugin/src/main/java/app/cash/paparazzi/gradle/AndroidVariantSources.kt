package app.cash.paparazzi.gradle

import com.android.build.api.variant.Variant
import com.android.build.gradle.internal.publishing.AndroidArtifacts
import org.gradle.api.file.Directory
import org.gradle.api.file.FileCollection
import org.gradle.api.provider.Provider

/**
 * All the relevant sources for a given Android variant.
 */
internal class AndroidVariantSources(
  private val variant: Variant,
  private val dependencies: ResourceDependencies
) {
  val localResourceDirs: Provider<List<Directory>>? by lazy {
    variant.sources.res?.all?.map { layers -> layers.flatten() }?.map { it.asReversed() }
  }

  // https://android.googlesource.com/platform/tools/base/+/96015063acd3455a76cdf1cc71b23b0828c0907f/build-system/gradle-core/src/main/java/com/android/build/gradle/tasks/MergeResources.kt#875
  val moduleResourceDirs: FileCollection by lazy {
    dependencies.modules(AndroidArtifacts.ArtifactType.ANDROID_RES.type)
  }

  val aarExplodedDirs: FileCollection by lazy {
    dependencies.libraries(AndroidArtifacts.ArtifactType.ANDROID_RES.type)
  }

  val localAssetDirs: Provider<List<Directory>>? by lazy {
    variant.sources.assets?.all?.map { layers -> layers.flatten() }?.map { it.asReversed() }
  }

  // https://android.googlesource.com/platform/tools/base/+/96015063acd3455a76cdf1cc71b23b0828c0907f/build-system/gradle-core/src/main/java/com/android/build/gradle/tasks/MergeResources.kt#875
  val moduleAssetDirs: FileCollection by lazy {
    dependencies.modules(AndroidArtifacts.ArtifactType.ASSETS.type)
  }

  val aarAssetDirs: FileCollection by lazy {
    dependencies.libraries(AndroidArtifacts.ArtifactType.ASSETS.type)
  }

  val packageAwareArtifactFiles: FileCollection by lazy {
    dependencies.all(AndroidArtifacts.ArtifactType.SYMBOL_LIST_WITH_PACKAGE_NAME.type)
  }
}
