/*
 * Copyright (C) 2019 Square, Inc.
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

import app.cash.paparazzi.SnapshotHandler.FrameHandler
import app.cash.paparazzi.internal.ImageUtils
import app.cash.paparazzi.internal.PaparazziJson
import app.cash.paparazzi.internal.apng.ApngReader
import app.cash.paparazzi.internal.apng.ApngWriter
import com.google.common.base.CharMatcher
import com.google.common.io.Files
import okio.BufferedSink
import okio.FileSystem
import okio.HashingSink
import okio.Path.Companion.toPath
import okio.blackholeSink
import okio.buffer
import okio.sink
import okio.source
import java.awt.image.BufferedImage
import java.io.File
import java.nio.file.AccessDeniedException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.StandardCopyOption
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import javax.imageio.ImageIO
import java.nio.file.Files as NioFiles

/**
 * Creates an HTML report that avoids writing files that have already been written.
 *
 * Images and videos are named by hashes of their contents. Paparazzi won't write two images or videos with the same
 * contents. Note that the images/ directory includes the individual frames of each video.
 *
 * Runs are named by their date.
 *
 * ```
 * images
 *   088c60580f06efa95c37fd8e754074729ee74a06.png
 *   93f9a81cb594280f4b3898d90dfad8c8ea969b01.png
 *   22d37abd0841ba2a8d0bd635954baf7cbfaa269b.png
 *   a4769e43cc5901ef28c0d46c46a44ea6429cbccc.png
 * videos
 *   d1cddc5da2224053f2af51f4e69a76de4e61fc41.mov
 * runs
 *   20190626002322_b9854e.js
 *   20190626002345_b1e882.js
 * index.html
 * index.js
 * paparazzi.js
 * ```
 */
public class HtmlReportWriter @JvmOverloads constructor(
  private val runName: String = defaultRunName(),
  private val rootDirectory: File = File(System.getProperty("paparazzi.report.dir")),
  private val maxPercentDifference: Double,
  private val differ: Differ = determineDiffer(),
  snapshotRootDirectory: File = File(System.getProperty("paparazzi.snapshot.dir"))
) : SnapshotHandler {
  private val runsDirectory: File = File(rootDirectory, "runs")
  private val imagesDirectory: File = File(rootDirectory, "images")
  private val videosDirectory: File = File(rootDirectory, "videos")

  private val goldenImagesDirectory = File(snapshotRootDirectory, "images")
  private val goldenVideosDirectory = File(snapshotRootDirectory, "videos")

  private val shots = mutableListOf<Snapshot>()

  private val isRecording: Boolean =
    System.getProperty("paparazzi.test.record")?.toBoolean() == true
  private val overwriteOnMaxPercentDifference: Boolean =
    System.getProperty("paparazzi.test.record.overwriteOnMaxPercentDifference")?.toBoolean() == true

  init {
    runsDirectory.mkdirs()
    imagesDirectory.mkdirs()
    videosDirectory.mkdirs()
    writeStaticFiles()
    writeRunJs()
    writeIndexJs()
  }

  override fun newFrameHandler(snapshot: Snapshot, frameCount: Int, fps: Int): FrameHandler {
    return object : FrameHandler {
      val snapshotDir = if (fps == -1) imagesDirectory else videosDirectory
      val goldenDir = if (fps == -1) goldenImagesDirectory else goldenVideosDirectory
      val hashes = mutableListOf<String>()
      val snapshotTmpFile = File(snapshotDir, snapshot.toFileName(extension = "temp.png"))
      val writer = ApngWriter(snapshotTmpFile.path.toPath(), fps)

      override fun handle(image: BufferedImage) {
        writer.writeImage(image)
        hashes += hash(image)
      }

      override fun close() {
        if (hashes.isEmpty()) return
        writer.close()
        // Frame timing is part of a video's contents, even when all its pixels are unchanged.
        val snapshotHash = hash(hashes, fps)
        val snapshotFile = File(snapshotDir, "$snapshotHash.png")
        Files.move(snapshotTmpFile, snapshotFile)
        snapshotTmpFile.delete()

        if (isRecording) {
          val goldenFile = File(goldenDir, snapshot.toFileName("_", "png"))
          if (!overwriteOnMaxPercentDifference || !goldenFile.exists()) {
            snapshotFile.copyTo(target = goldenFile, overwrite = true)
          } else if (fps != -1) {
            if (apngExceedsThreshold(snapshotFile, goldenFile)) {
              snapshotFile.copyTo(target = goldenFile, overwrite = true)
            }
          } else {
            val result = ImageUtils.compareImages(
              goldenImage = ImageIO.read(goldenFile),
              image = ImageIO.read(snapshotFile),
              differ = differ
            )
            if (result.second > maxPercentDifference) {
              snapshotFile.copyTo(target = goldenFile, overwrite = true)
            }
          }
        }

        shots += snapshot.copy(file = snapshotFile.toJsonPath())
      }
    }
  }

  private fun apngExceedsThreshold(snapshotFile: File, goldenFile: File): Boolean {
    ApngReader(FileSystem.SYSTEM.openReadOnly(goldenFile.path.toPath())).use { goldenReader ->
      ApngReader(FileSystem.SYSTEM.openReadOnly(snapshotFile.path.toPath())).use { snapshotReader ->
        if (goldenReader.frameCount != snapshotReader.frameCount) return true
        while (!goldenReader.isFinished() && !snapshotReader.isFinished()) {
          val goldenFrame = goldenReader.readNextFrame() ?: return true
          val snapshotFrame = snapshotReader.readNextFrame() ?: return true
          if (goldenReader.getFps() != snapshotReader.getFps()) return true
          val (_, percentDifferent) = ImageUtils.compareImages(goldenFrame, snapshotFrame, differ)
          if (percentDifferent > maxPercentDifference) return true
        }
      }
    }
    return false
  }

  /** Returns a SHA-1 hash of the pixels of [image]. */
  private fun hash(image: BufferedImage): String {
    val hashingSink = HashingSink.sha1(blackholeSink())
    hashingSink.buffer().use { sink ->
      sink.writeInt(image.width)
      sink.writeInt(image.height)
      for (y in 0 until image.height) {
        for (x in 0 until image.width) {
          sink.writeInt(image.getRGB(x, y))
        }
      }
    }
    return hashingSink.hash.hex()
  }

  /** Returns a SHA-1 hash of [lines] and, for animations, [fps]. */
  private fun hash(lines: List<String>, fps: Int): String {
    val hashingSink = HashingSink.sha1(blackholeSink())
    hashingSink.buffer().use { sink ->
      if (fps != -1) {
        sink.writeUtf8("fps:$fps\n")
      }
      for (hash in lines) {
        sink.writeUtf8(hash)
        sink.writeUtf8("\n")
      }
    }
    return hashingSink.hash.hex()
  }

  /** Release all resources and block until everything has been written to the file system. */
  override fun close() {
    writeRunJs()
  }

  /**
   * Emits the all runs index, which reads like JSON with an executable header.
   *
   * ```
   * window.all_runs = [
   *   "20190319153912aaab",
   *   "20190319153917bcfe"
   * ];
   * ```
   */
  private fun writeIndexJs() {
    val runNames = mutableListOf<String>()
    val runs = runsDirectory.list().sorted()
    for (run in runs) {
      if (run.endsWith(".js")) {
        runNames += run.substring(0, run.length - 3)
      }
    }

    File(rootDirectory, "index.js").writeAtomically {
      writeUtf8("window.all_runs = ")
      PaparazziJson.listOfStringsAdapter.toJson(this, runNames)
      writeUtf8(";")
    }
  }

  /**
   * Emits a run index, which reads like JSON with an executable header.
   *
   * ```
   * window.runs["20190319153912aaab"] = [
   *   {
   *     "name": "loading",
   *     "testName": "app.cash.CelebrityTest#testSettings",
   *     "timestamp": "2019-03-20T10:27:43Z",
   *     "tags": ["redesign"],
   *     "file": "loading.png"
   *   },
   *   {
   *     "name": "error",
   *     "testName": "app.cash.CelebrityTest#testSettings",
   *     "timestamp": "2019-03-20T10:27:43Z",
   *     "tags": ["redesign"],
   *     "file": "error.png"
   *   }
   * ];
   * ```
   */
  private fun writeRunJs() {
    val runJs = File(runsDirectory, "${runName.sanitizeForFilename()}.js")
    runJs.writeAtomically {
      writeUtf8("window.runs[\"$runName\"] = ")
      PaparazziJson.listOfShotsAdapter.toJson(this, shots)
      writeUtf8(";")
    }
  }

  private fun writeStaticFiles() {
    for (staticFile in listOf("index.html", "paparazzi.js")) {
      File(rootDirectory, staticFile).writeAtomically {
        writeAll(HtmlReportWriter::class.java.classLoader.getResourceAsStream(staticFile).source())
      }
    }
  }

  private fun File.writeAtomically(writerAction: BufferedSink.() -> Unit) {
    // Unique temp file: concurrent writers (e.g. Gradle maxParallelForks) must not share
    // the same temp path. https://github.com/cashapp/paparazzi/issues/1727
    val tmpFile = File(parentFile, "$name-${UUID.randomUUID()}.tmp")
    tmpFile.sink()
      .buffer()
      .use { sink ->
        sink.writerAction()
      }
    // Atomically replace the destination instead of delete-then-rename: deleting first lets a
    // concurrent writer's file disappear between our delete and our rename, and File.renameTo
    // silently fails on Windows when the destination already exists. Windows can transiently
    // deny a replace while another writer replaces the same file, so retry briefly.
    val maxAttempts = 50
    for (attempt in 1..maxAttempts) {
      try {
        NioFiles.move(
          tmpFile.toPath(),
          toPath(),
          StandardCopyOption.ATOMIC_MOVE,
          StandardCopyOption.REPLACE_EXISTING
        )
        return
      } catch (e: AtomicMoveNotSupportedException) {
        // Filesystem without atomic rename support: best-effort replace.
        NioFiles.move(tmpFile.toPath(), toPath(), StandardCopyOption.REPLACE_EXISTING)
        return
      } catch (e: AccessDeniedException) {
        if (attempt == maxAttempts) throw e
        Thread.sleep(minOf(10L, 2L * attempt))
      } catch (e: FileAlreadyExistsException) {
        if (attempt == maxAttempts) throw e
        Thread.sleep(minOf(10L, 2L * attempt))
      }
    }
  }

  private fun File.toJsonPath(): String = relativeTo(rootDirectory).invariantSeparatorsPath
}

internal fun defaultRunName(): String {
  val now = Date()
  val timestamp = SimpleDateFormat("yyyyMMddHHmmss", Locale.US).format(now)
  val token = UUID.randomUUID().toString().substring(0, 6)
  return "${timestamp}_$token"
}

internal val filenameSafeChars = CharMatcher.inRange('a', 'z')
  .or(CharMatcher.inRange('0', '9'))
  .or(CharMatcher.anyOf("_-.~@^()[]{}:;,"))

internal fun String.sanitizeForFilename(): String {
  return filenameSafeChars.negate().replaceFrom(lowercase(Locale.US), '_')
}
