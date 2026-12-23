/*
 * Copyright (C) 2026 Square, Inc.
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
package app.cash.paparazzi.gradle.reporting

import com.squareup.moshi.Json
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import java.io.File
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

internal const val VERIFICATION_MANIFEST_FILE_NAME: String = "verification-manifest.json"
internal const val VERIFICATION_FAILURE_SUFFIX: String = ".verification.json"

internal data class VerificationFailureRecord(
  @Json(name = "package")
  val packageName: String,
  val className: String,
  val methodName: String,
  val name: String? = null,
  val status: String = "failed",
  val failureReason: String,
  val message: String,
  val expected: String,
  val actual: String? = null,
  val diff: String
) {
  val fullyQualifiedClassName: String
    get() = if (packageName.isEmpty()) className else "$packageName.$className"
}

internal data class VerificationManifestRecord(
  val version: Int = 1,
  val failures: List<VerificationFailureRecord>
)

internal object VerificationManifestReader {
  private val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
  private val failureAdapter = moshi.adapter(VerificationFailureRecord::class.java)
  private val manifestAdapter = moshi.adapter(VerificationManifestRecord::class.java).indent("  ")

  fun loadDiffRegistry(failureDir: File): Map<Pair<String, String>, List<DiffImage>> {
    if (!failureDir.exists()) return emptyMap()

    val sidecarFailures = readSidecarFailures(failureDir)
    if (sidecarFailures.isNotEmpty()) {
      writeAggregatedManifest(failureDir, sidecarFailures)
    }

    val diffsByTest = linkedMapOf<Pair<String, String>, MutableList<DiffImage>>()
    val coveredDiffs = mutableSetOf<String>()

    for (failure in sidecarFailures) {
      val diffFile = File(failure.diff)
      if (!diffFile.isFile) continue
      coveredDiffs += diffFile.name
      diffsByTest.getOrPut(failure.fullyQualifiedClassName to failure.methodName) { mutableListOf() }
        .add(diffFile.toDiffImage())
    }

    failureDir.listFiles()
      ?.filter { it.name.startsWith("delta-") && it.name.endsWith(".png") && it.name !in coveredDiffs }
      ?.forEach { diff ->
        val key = parseDeltaFileName(diff.name) ?: return@forEach
        diffsByTest.getOrPut(key) { mutableListOf() }.add(diff.toDiffImage())
      }

    return diffsByTest
  }

  internal fun parseDeltaFileName(fileName: String): Pair<String, String>? {
    val nameSegments = fileName.split("_", limit = 3)
    if (nameSegments.size < 3) return null
    val testClassPackage = nameSegments[0].replace("delta-", "")
    val testClass = "$testClassPackage.${nameSegments[1]}"
    val testMethodWithLabel = nameSegments[2].removeSuffix(".png")
    return testClass to testMethodWithLabel
  }

  private fun readSidecarFailures(failureDir: File): List<VerificationFailureRecord> {
    val files = failureDir.listFiles() ?: return emptyList()
    return files
      .filter { it.isFile && it.name.endsWith(VERIFICATION_FAILURE_SUFFIX) }
      .sortedBy { it.name }
      .mapNotNull { file -> runCatching { failureAdapter.fromJson(file.readText()) }.getOrNull() }
  }

  private fun writeAggregatedManifest(failureDir: File, failures: List<VerificationFailureRecord>) {
    File(failureDir, VERIFICATION_MANIFEST_FILE_NAME)
      .writeText(manifestAdapter.toJson(VerificationManifestRecord(failures = failures)))
  }

  @OptIn(ExperimentalEncodingApi::class)
  private fun File.toDiffImage(): DiffImage =
    DiffImage(
      path = path,
      base64EncodedImage = Base64.encode(readBytes())
    )
}
