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
package app.cash.paparazzi.internal.verification

import app.cash.paparazzi.Snapshot
import app.cash.paparazzi.internal.PaparazziJson
import com.squareup.moshi.Json
import java.io.File
import java.io.RandomAccessFile

internal const val VERIFICATION_MANIFEST_VERSION: Int = 1
internal const val VERIFICATION_MANIFEST_FILE_NAME: String = "verification-manifest.json"
internal const val VERIFICATION_FAILURE_SUFFIX: String = ".verification.json"

internal enum class VerificationFailureReason {
  @Json(name = "image_diff")
  IMAGE_DIFF,

  @Json(name = "missing_reference")
  MISSING_REFERENCE,

  @Json(name = "size_mismatch")
  SIZE_MISMATCH,

  @Json(name = "video_diff")
  VIDEO_DIFF
}

internal data class VerificationFailure(
  @Json(name = "package")
  val packageName: String,
  val className: String,
  val methodName: String,
  val name: String? = null,
  val status: String = "failed",
  val failureReason: VerificationFailureReason,
  val message: String,
  val expected: String,
  val actual: String? = null,
  val diff: String
) {
  val fullyQualifiedClassName: String
    get() = if (packageName.isEmpty()) className else "$packageName.$className"
}

internal data class VerificationManifest(
  val version: Int = VERIFICATION_MANIFEST_VERSION,
  val failures: List<VerificationFailure>
)

internal object VerificationManifestIo {
  private val failureAdapter = PaparazziJson.moshi.adapter(VerificationFailure::class.java).indent("  ")
  private val manifestAdapter = PaparazziJson.moshi.adapter(VerificationManifest::class.java).indent("  ")
  private val jvmLock = Any()

  fun sidecarFile(failureDir: File, snapshotFileName: String): File =
    File(failureDir, snapshotFileName.removeSuffix(".png") + VERIFICATION_FAILURE_SUFFIX)

  fun writeFailure(failureDir: File, snapshotFileName: String, failure: VerificationFailure) {
    failureDir.mkdirs()
    writeAtomically(sidecarFile(failureDir, snapshotFileName), failureAdapter.toJson(failure))
    writeManifest(failureDir)
  }

  fun readFailure(file: File): VerificationFailure? =
    runCatching { failureAdapter.fromJson(file.readText()) }.getOrNull()

  fun readFailures(failureDir: File): List<VerificationFailure> {
    val files = failureDir.listFiles() ?: return emptyList()
    return files
      .filter { it.isFile && it.name.endsWith(VERIFICATION_FAILURE_SUFFIX) }
      .sortedBy { it.name }
      .mapNotNull(::readFailure)
  }

  fun writeManifest(failureDir: File, failures: List<VerificationFailure>? = null) {
    failureDir.mkdirs()
    val lockFile = File(failureDir, "$VERIFICATION_MANIFEST_FILE_NAME.lock")
    synchronized(jvmLock) {
      RandomAccessFile(lockFile, "rw").channel.use { channel ->
        channel.lock().use {
          val manifestFailures = failures ?: readFailures(failureDir)
          writeAtomically(
            File(failureDir, VERIFICATION_MANIFEST_FILE_NAME),
            manifestAdapter.toJson(VerificationManifest(failures = manifestFailures))
          )
        }
      }
    }
  }

  fun readManifest(file: File): VerificationManifest? =
    runCatching { manifestAdapter.fromJson(file.readText()) }.getOrNull()

  fun failureFromSnapshot(
    snapshot: Snapshot,
    failureReason: VerificationFailureReason,
    message: String,
    expected: File,
    actual: File?,
    diff: File
  ): VerificationFailure =
    VerificationFailure(
      packageName = snapshot.testName.packageName,
      className = snapshot.testName.className,
      methodName = snapshot.testName.methodName,
      name = snapshot.name,
      failureReason = failureReason,
      message = message.trim(),
      expected = expected.absolutePath,
      actual = actual?.takeIf { it.exists() }?.absolutePath,
      diff = diff.absolutePath
    )

  private fun writeAtomically(target: File, contents: String) {
    val tmp = File(target.parentFile, "${target.name}.${Thread.currentThread().threadId()}.tmp")
    tmp.writeText(contents)
    if (target.exists() && !target.delete()) {
      tmp.delete()
      error("Unable to replace $target")
    }
    if (!tmp.renameTo(target)) {
      target.writeText(contents)
      tmp.delete()
    }
  }
}
