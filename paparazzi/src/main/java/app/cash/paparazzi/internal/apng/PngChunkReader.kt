package app.cash.paparazzi.internal.apng

import app.cash.paparazzi.internal.apng.PngConstants.Header
import app.cash.paparazzi.internal.apng.PngConstants.PNG_SIG
import okio.ByteString
import okio.FileHandle
import okio.buffer
import java.io.Closeable
import java.io.IOException
import java.util.zip.CRC32

/** Reads a chunk header, then either checks and returns its payload or seeks past it. */
internal class PngChunkReader(private val file: FileHandle) : Closeable {
  private val source = file.source().buffer()
  private val type = ByteArray(4)
  private val crc = CRC32()

  var length = 0
    private set

  fun readSignature() {
    val signature = source.readByteString(PNG_SIG.size.toLong())
    if (signature != PNG_SIG) {
      throw IOException("Missing valid PNG header expected: [${PNG_SIG.hex()}] actual: [${signature.hex()}]")
    }
  }

  fun reset() = file.reposition(source, PNG_SIG.size.toLong())

  fun nextIs(header: Header): Boolean {
    source.require(8)
    return header.bytes.indices.all { source.buffer[4L + it] == header.bytes[it] }
  }

  // Unknown chunks can be skipped by metadata-only readers.
  fun nextHeader(): Header? {
    length = source.readInt()
    if (length < 0) throw IOException("Invalid PNG chunk length")
    source.readFully(type)
    return Header.entries.firstOrNull { it.bytes.contentEquals(type) }
  }

  fun startsWith(prefix: ByteString) = length >= prefix.size && source.rangeEquals(0, prefix)

  fun readData(): ByteArray {
    val data = source.readByteArray(length.toLong())
    crc.reset()
    crc.update(type)
    crc.update(data)
    if (source.readInt() != crc.value.toInt()) {
      throw IOException("CRC Mismatch decoding ${type.decodeToString()}, invalid data")
    }
    return data
  }

  fun skipData() {
    val count = length + 4L // Include CRC.
    if (count <= source.buffer.size) {
      source.skip(count)
    } else {
      file.reposition(source, file.position(source) + count)
    }
  }

  override fun close() {
    source.close()
    file.close()
  }
}
