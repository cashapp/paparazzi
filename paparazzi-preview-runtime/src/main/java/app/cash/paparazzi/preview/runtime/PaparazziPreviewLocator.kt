package app.cash.paparazzi.preview.runtime

import java.util.ServiceLoader

/**
 * Finds the [PaparazziPreviewProvider]s registered on the classpath with [ServiceLoader].
 *
 * A module's tests only see the previews it declares itself. Providers from dependencies are on
 * the test classpath too, so they are filtered out by namespace.
 */
public object PaparazziPreviewLocator {
  private val cache = mutableMapOf<ClassLoader, List<PaparazziPreviewProvider>>()

  /**
   * Every provider visible to [classLoader], de-duplicated and sorted by namespace and manifest id
   * so parameterized test order, and therefore snapshot names, is stable.
   */
  @Synchronized
  public fun providers(
    classLoader: ClassLoader = PaparazziPreviewLocator::class.java.classLoader
  ): List<PaparazziPreviewProvider> =
    cache.getOrPut(classLoader) {
      ServiceLoader.load(PaparazziPreviewProvider::class.java, classLoader)
        .distinctBy { it.namespace to it.manifestId }
        .sortedWith(compareBy({ it.namespace }, { it.manifestId }))
    }

  /** The previews declared by the module whose namespace is exactly [namespace]. */
  public fun previews(
    namespace: String,
    classLoader: ClassLoader = PaparazziPreviewLocator::class.java.classLoader
  ): List<PaparazziPreviewData> =
    providers(classLoader)
      .filter { it.namespace == namespace }
      .flatMap { it.previews() }

  /** Drops cached results, for tests that swap class loaders. */
  @Synchronized
  public fun reset() {
    cache.clear()
  }
}
