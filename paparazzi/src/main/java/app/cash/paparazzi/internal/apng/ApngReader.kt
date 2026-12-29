/*
 * Copyright (C) 2023 Square, Inc.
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

package app.cash.paparazzi.internal.apng

import app.cash.paparazzi.internal.apng.PngConstants.Header
import app.cash.paparazzi.internal.apng.PngConstants.Header.ACTL
import app.cash.paparazzi.internal.apng.PngConstants.Header.FCTL
import app.cash.paparazzi.internal.apng.PngConstants.Header.FDAT
import app.cash.paparazzi.internal.apng.PngConstants.Header.IDAT
import app.cash.paparazzi.internal.apng.PngConstants.Header.IEND
import app.cash.paparazzi.internal.apng.PngConstants.Header.IHDR
import app.cash.paparazzi.internal.apng.PngConstants.PNG_COLOR_TYPE_RGB
import app.cash.paparazzi.internal.apng.PngConstants.PNG_COLOR_TYPE_RGBA
import okio.Buffer
import okio.BufferedSource
import okio.FileHandle
import java.awt.image.BufferedImage
import java.awt.image.ColorModel
import java.awt.image.DataBufferInt
import java.awt.image.Raster
import java.io.Closeable
import java.io.IOException
import java.util.zip.Inflater

/**
 * Provides a simple sub-spec implementation for reading APNG files. Only handles
 * chunks which are implemented by the writer.
 */
internal class ApngReader(fileHandle: FileHandle) : Closeable {
  private val chunks = PngChunkReader(fileHandle)
  private val inflateBuffer = ByteArray(8192)

  private lateinit var scratchSpace: IntArray

  private var frameInfo: FrameInfo? = null
  private var hasAlpha = false
  private var sequenceNumber = -1

  var frameCount = 1
  var frameNumber = 0
  var width = 0
  var height = 0

  init {
    try {
      chunks.readSignature()
      processMetadata()
    } catch (failure: Throwable) {
      chunks.close()
      throw failure
    }
  }

  fun readNextFrame(): BufferedImage? {
    if (isFinished()) return null

    if (frameNumber == 0) {
      processTo(IDAT)
    } else {
      processTo(FDAT)
    }

    return getFrame()
  }

  fun getFps(): Int {
    return frameInfo?.delayDenominator?.toInt() ?: 0
  }

  fun reset() {
    frameNumber = 0
    sequenceNumber = -1
    frameInfo = null

    chunks.reset()
    processMetadata()
  }

  private fun processMetadata() {
    processTo(IHDR)

    if (chunks.nextIs(ACTL)) {
      processTo(ACTL)
    }
  }

  fun isFinished() = chunks.nextIs(IEND)

  override fun close() = chunks.close()

  private fun processTo(header: Header) {
    do {
      val currentHeader = chunks.nextHeader() ?: throw IOException("Unsupported PNG chunk")
      val data = Buffer().write(chunks.readData())
      when (currentHeader) {
        IHDR -> data.readIHDR()
        Header.ITXT -> Unit // PngHierarchy reads the text separately during still verification.
        ACTL -> data.readACTL()
        FCTL -> data.readFCTL()
        IDAT -> data.readIDAT()
        FDAT -> data.readFDAT()
        IEND -> throw IOException("PNG ended while processing to $header")
      }
    } while (!header.bytes.contentEquals(currentHeader.bytes) && !isFinished())
  }

  private fun BufferedSource.readIHDR() {
    width = readInt()
    height = readInt()
    scratchSpace = IntArray(width * height)

    skip(1L) // Bit depth
    hasAlpha = when (readByte()) {
      PNG_COLOR_TYPE_RGB -> false
      PNG_COLOR_TYPE_RGBA -> true
      else -> throw IOException("Unsupported color model")
    }
  }

  private fun BufferedSource.readACTL() {
    frameCount = readInt()
  }

  private fun BufferedSource.readFCTL() {
    val nextSequence = readInt()
    frameInfo = FrameInfo(
      width = readInt(),
      height = readInt(),
      offsetX = readInt(),
      offsetY = readInt(),
      delayNumerator = readShort(),
      delayDenominator = readShort()
    )

    if (sequenceNumber + 1 != nextSequence) {
      throw IOException("Out of order sequence, expected: ${sequenceNumber + 1} actual: $nextSequence")
    }
    sequenceNumber = nextSequence
  }

  private fun BufferedSource.readIDAT() {
    decompress().decodeToScratchSpace()
  }

  private fun BufferedSource.readFDAT() {
    val nextSequence = readInt()
    if (sequenceNumber + 1 != nextSequence) {
      throw IOException("Out of order sequence, expected: ${sequenceNumber + 1} actual: $nextSequence")
    }
    sequenceNumber = nextSequence
    decompress().decodeToScratchSpace()
  }

  private fun BufferedSource.decompress(): Buffer {
    val inflater = Inflater().apply {
      setInput(readByteArray())
    }

    try {
      return Buffer().apply {
        do {
          val byteCount = inflater.inflate(inflateBuffer)
          write(inflateBuffer, 0, byteCount)
        } while (!inflater.finished() && byteCount != 0)
      }
    } finally {
      inflater.end()
    }
  }

  private fun BufferedSource.decodeToScratchSpace() {
    val frameWidth = frameInfo?.width ?: width
    val frameHeight = frameInfo?.height ?: height
    val frameOffsetX = frameInfo?.offsetX ?: 0
    val frameOffsetY = frameInfo?.offsetY ?: 0

    for (y in 0 until frameHeight) {
      val filterByte = readByte()
      if (filterByte != 0.toByte()) {
        throw IOException("Only filter None is supported, $filterByte")
      }

      for (x in 0 until frameWidth) {
        val rgba = if (hasAlpha) {
          readInt()
        } else {
          ((readByte().toInt() and 0xFF) shl 24) or
            ((readByte().toInt() and 0xFF) shl 16) or
            ((readByte().toInt() and 0xFF) shl 8) or
            0xFF
        }

        val argb = rgba.rotateRight(8)
        val position = ((frameOffsetY + y) * width) + frameOffsetX + x
        scratchSpace[position] = argb
      }
    }

    frameNumber++
  }

  private fun getFrame(): BufferedImage {
    val buffer = DataBufferInt(scratchSpace, scratchSpace.size)
    val bandMasks = intArrayOf(0xFF0000, 0xFF00, 0xFF, -0x1000000)
    val raster = Raster.createPackedRaster(buffer, width, height, width, bandMasks, null)
    val cm = ColorModel.getRGBdefault()

    return BufferedImage(cm, raster, cm.isAlphaPremultiplied, null)
  }

  private data class FrameInfo(
    val width: Int,
    val height: Int,
    val offsetX: Int,
    val offsetY: Int,
    val delayNumerator: Short,
    val delayDenominator: Short
  )
}
