/*
 * Copyright (C) 2027 Square, Inc.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package app.cash.paparazzi.internal.resources

import com.android.ide.common.resources.ResourceRepository
import com.android.ide.common.resources.configuration.FolderConfiguration
import com.android.ide.common.util.PathString
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.Callable
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutionException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Future
import kotlin.io.path.name

/**
 * Framework and library resources, loaded for the default language up front and for other languages
 * when a session asks for them.
 *
 * A session only ever resolves resources for its own locale; layoutlib ignores the locale of a
 * configuration context. Translations make up most of a library's resources, so they are only
 * loaded for the languages sessions use.
 */
internal class LocalizedResources private constructor(
  private var framework: FrameworkResourceRepository,
  private val libraries: List<Library>,
  private val projectResources: ProjectResourceRepository
) {
  private val projectResourcesByLanguage = HashMap<String?, AppResourceRepository>()

  /** Framework resources with [language] loaded, along with every language loaded before it. */
  @Synchronized
  fun framework(language: String?): ResourceRepository {
    if (language != null) {
      framework = framework.loadMissingLanguages(setOf(language))
    }
    return framework
  }

  /** The project's resources and its libraries' resources in the default language and [language]. */
  @Synchronized
  fun project(language: String?): ResourceRepository =
    projectResourcesByLanguage.getOrPut(language) {
      // Each library's translations follow it, keeping the libraries' order of precedence.
      AppResourceRepository.create(
        projectResources,
        libraries.flatMap { listOfNotNull(it.defaultLanguage, language?.let(it::language)) }
      )
    }

  @Synchronized
  internal fun loadedLibraryRepositories(): List<AarSourceResourceRepository> =
    libraries.flatMap { listOf(it.defaultLanguage) + it.languages.values.filterNotNull() }

  private class Library(private val resourceDirectory: Path, val defaultLanguage: AarSourceResourceRepository) {
    val languages = HashMap<String, AarSourceResourceRepository?>()

    fun language(language: String): AarSourceResourceRepository? =
      languages.getOrPut(language) { load(resourceDirectory) { it == language } }
  }

  companion object {
    /**
     * Loads the default language of the framework and each library, on [executor] when given. The
     * project's own resources are loaded in full: they are small, and kept as they are.
     */
    fun load(
      frameworkResourceDirectory: Path,
      libraryResourceDirectories: List<Path>,
      executor: ExecutorService? = null,
      projectResources: () -> ProjectResourceRepository
    ): LocalizedResources {
      fun <T> run(task: () -> T): Future<T> =
        executor?.submit(Callable(task)) ?: CompletableFuture.completedFuture(task())

      val framework = run {
        FrameworkResourceRepository.create(
          frameworkResourceDirectory,
          languagesToLoad = emptySet(),
          useCompiled9Patches = false
        )
      }
      val libraries = libraryResourceDirectories.map { directory ->
        run { Library(directory, load(directory) { it == null }!!) }
      }
      // The project's resources load here while the framework and libraries load on the executor.
      val project = projectResources()
      return LocalizedResources(framework.await(), libraries.map { it.await() }, project)
    }

    /**
     * Loads the folders of a library's res [directory] whose language matches [language], or null
     * when there are none. Folders whose names don't parse count as the default language, so they
     * are still offered to the loader as before.
     */
    private fun load(directory: Path, language: (String?) -> Boolean): AarSourceResourceRepository? {
      val folders = Files.list(directory).use { paths ->
        paths.filter { language(FolderConfiguration.getConfigForFolder(it.name)?.localeQualifier?.language) }.toList()
      }
      if (folders.isEmpty() && !language(null)) return null
      val isDefaultLanguage = language(null)
      return AarSourceResourceRepository.create(
        PathString(directory),
        folders.map(::PathString),
        libraryName = directory.parent.name, // segment before /res
        includeIds = isDefaultLanguage
      )
    }

    /** Rethrows a loading failure as itself, rather than wrapped in an [ExecutionException]. */
    private fun <T> Future<T>.await(): T =
      try {
        get()
      } catch (e: ExecutionException) {
        throw e.cause ?: e
      }
  }
}
