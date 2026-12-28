/*
 * Copyright (C) 2020 Square, Inc.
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
package app.cash.paparazzi

import app.cash.paparazzi.Differ
import app.cash.paparazzi.SnapshotHandler.FrameHandler
import app.cash.paparazzi.internal.ImageUtils
import app.cash.paparazzi.internal.PaparazziJson
import app.cash.paparazzi.internal.apng.ApngVerifier
import app.cash.paparazzi.internal.differs.DeltaE2000
import app.cash.paparazzi.internal.differs.Flip
import app.cash.paparazzi.internal.differs.Mssim
import app.cash.paparazzi.internal.differs.OffByTwo
import app.cash.paparazzi.internal.differs.PixelPerfect
import app.cash.paparazzi.internal.differs.Sift
import com.squareup.moshi.JsonDataException
import okio.Path.Companion.toOkioPath
import java.awt.image.BufferedImage
import java.awt.image.BufferedImage.TYPE_INT_ARGB
import java.io.File
import java.io.IOException
import javax.imageio.ImageIO

public class SnapshotVerifier @JvmOverloads constructor(
  private val maxPercentDifference: Double,
  private val rootDirectory: File = File(System.getProperty("paparazzi.snapshot.dir")),
  private val differ: Differ = determineDiffer()
) : SnapshotHandler {
  private val imagesDirectory: File = File(rootDirectory, "images")
  private val videosDirectory: File = File(rootDirectory, "videos")

  init {
    imagesDirectory.mkdirs()
    videosDirectory.mkdirs()
  }

  override fun newFrameHandler(snapshot: Snapshot, frameCount: Int, fps: Int): FrameHandler {
    return object : FrameHandler, ArtifactFrameHandler {
      val snapshotDir = if (fps == -1) imagesDirectory else videosDirectory
      val expected = File(snapshotDir, snapshot.toFileName(extension = "png"))
      val failurePath = File(failureDir, "delta-${expected.name}").toOkioPath()
      val pngVerifier: ApngVerifier? = if (fps != -1) {
        ApngVerifier(expected.toOkioPath(), failurePath, fps, frameCount, maxPercentDifference, differ = differ)
      } else {
        null
      }

      override fun handle(image: BufferedImage) {
        if (pngVerifier != null) {
          pngVerifier.verifyFrame(image)
          return
        }

        val goldenImage = if (!expected.exists()) {
          // Stub image for comparison and to proceed with failure output
          BufferedImage(image.width, image.height, TYPE_INT_ARGB)
        } else {
          ImageIO.read(expected)
        } ?: throw NullPointerException(
          """
          Failed to read the snapshot file from the file system.

          If your project uses git LFS, it's possible that it's misconfigured on your machine and
          Paparazzi has just loaded a pointer file instead of the real snapshot file. Follow git
          LFS troubleshooting instructions and try again.

          """.trimIndent()
        )
        ImageUtils.assertImageSimilar(
          relativePath = expected.path,
          image = image,
          goldenImage = goldenImage,
          maxPercentDifferent = maxPercentDifference,
          failureDir = failureDir,
          differ = differ
        )
      }

      override fun handleJsonArtifact(name: String, content: String, failureImage: (() -> BufferedImage)?) {
        val goldenFile = snapshot.jsonArtifactFile(rootDirectory, name)
        val expectedContent = if (goldenFile.exists()) goldenFile.readText() else null
        val artifactDir = File(failureDir, "artifacts/$name")
        val actualFile = File(artifactDir, "actual/${goldenFile.name}")
        val diffFile = File(artifactDir, "diff/${goldenFile.nameWithoutExtension}.txt")

        val imageFile = File(artifactDir, "images/${snapshot.testName.fileStem()}/${expected.name}")
        if (expectedContent != null && jsonMatches(expectedContent, content)) {
          actualFile.delete()
          diffFile.delete()
          imageFile.delete()
          return
        }

        val failure = if (expectedContent == null) {
          "Golden artifact not found for '$name'."
        } else {
          "Artifact mismatch for '$name'."
        }
        actualFile.writeArtifactText(content)
        diffFile.writeArtifactText(
          buildString {
            appendLine(failure)
            appendLine("Expected file: ${goldenFile.path}")
            appendLine("Actual file: ${actualFile.path}")
            if (expectedContent != null) {
              appendLine()
              appendLine("Expected:")
              appendLine(expectedContent)
            }
            appendLine()
            appendLine("Actual:")
            appendLine(content)
          }
        )
        val error = AssertionError("$failure Expected ${goldenFile.path}. See ${actualFile.path} and ${diffFile.path}.")
        if (failureImage != null && System.getProperty("paparazzi.reportType") == "native") {
          try {
            val image = failureImage()
            imageFile.parentFile.mkdirs()
            check(ImageIO.write(image, "png", imageFile)) { "No PNG writer available for $imageFile" }
          } catch (imageFailure: Throwable) {
            imageFile.delete()
            error.addSuppressed(imageFailure)
          }
        }
        throw error
      }

      override fun close() {
        try {
          pngVerifier?.assertFinished()
        } finally {
          pngVerifier?.close()
        }
      }
    }
  }

  override fun close(): Unit = Unit

  private companion object {
    fun jsonMatches(expected: String, actual: String): Boolean {
      val adapter = PaparazziJson.moshi.adapter(Any::class.java)
      return try {
        adapter.fromJson(expected) == adapter.fromJson(actual)
      } catch (_: IOException) {
        false
      } catch (_: JsonDataException) {
        false
      }
    }

    /** Directory where to write the thumbnails and deltas. */
    private val failureDir: File
      get() {
        val path = System.getProperty("paparazzi.failures.dir")
          ?: error("paparazzi.failures.dir system property is required")
        return File(path).apply { mkdirs() }
      }
  }
}

internal fun determineDiffer() =
  System.getProperty("app.cash.paparazzi.differ")?.lowercase().let { differ ->
    when (differ) {
      "offbytwo" -> OffByTwo
      "pixelperfect" -> PixelPerfect
      "mssim" -> Mssim
      "sift" -> Sift
      "flip" -> Flip
      "de2000" -> DeltaE2000
      null, "", "default" -> OffByTwo
      else -> error("Unknown differ type '$differ'.")
    }
  }
