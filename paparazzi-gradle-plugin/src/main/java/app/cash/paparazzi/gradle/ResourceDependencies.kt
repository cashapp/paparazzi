/*
 * Copyright (C) 2026 Square, Inc.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package app.cash.paparazzi.gradle

import app.cash.paparazzi.gradle.utils.artifactsFor
import org.gradle.api.artifacts.Configuration
import org.gradle.api.artifacts.component.ComponentIdentifier
import org.gradle.api.artifacts.component.ProjectComponentIdentifier
import org.gradle.api.file.FileCollection

/** The dependencies whose resources and assets Paparazzi reads. */
internal class ResourceDependencies(
  private val classpath: Configuration,
  private val includes: (ComponentIdentifier) -> Boolean
) {
  fun modules(artifactType: String): FileCollection {
    val includes = includes
    return files(artifactType) { it is ProjectComponentIdentifier && includes(it) }
  }

  fun libraries(artifactType: String): FileCollection {
    val includes = includes
    return files(artifactType) { it !is ProjectComponentIdentifier && includes(it) }
  }

  fun all(artifactType: String): FileCollection = files(artifactType, includes)

  private fun files(artifactType: String, filter: (ComponentIdentifier) -> Boolean): FileCollection =
    classpath.artifactsFor(artifactType, filter).artifactFiles
}
