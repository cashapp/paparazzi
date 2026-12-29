package app.cash.paparazzi.internal.apng

import app.cash.paparazzi.internal.PaparazziJson
import okio.Buffer
import okio.ByteString.Companion.encodeUtf8
import okio.FileSystem
import okio.InflaterSource
import okio.Path.Companion.toOkioPath
import okio.buffer
import okio.deflate
import java.io.File
import java.util.zip.Deflater
import java.util.zip.Inflater

/** One compressed UTF-8 iTXt chunk, with empty language and translated keyword fields. */
internal object PngHierarchy {
  private const val MAX_TEXT_BYTES = 1024 * 1024
  private val keyword = "paparazzi.accessibility\u0000".encodeUtf8()
  private val fields = byteArrayOf(1, 0, 0, 0)
  private val jsonAdapter = PaparazziJson.moshi.adapter(Any::class.java)

  fun write(buffer: Buffer, json: String) {
    val text = Buffer().writeUtf8(json)
    require(text.size <= MAX_TEXT_BYTES) { "Accessibility hierarchy exceeds 1 MiB" }
    buffer.write(keyword).write(fields)
    buffer.deflate(Deflater(Deflater.BEST_SPEED)).use { it.write(text, text.size) }
  }

  // Skip the pixel data and keep scanning through IEND to detect duplicates after IDAT.
  fun read(file: File): String? = readText(file)?.decodeToString(throwOnInvalidSequence = true)

  private fun readText(file: File): ByteArray? =
    PngChunkReader(FileSystem.SYSTEM.openReadOnly(file.toOkioPath())).use { chunks ->
      chunks.readSignature()
      var result: ByteArray? = null
      while (true) {
        val header = chunks.nextHeader()
        if (header == PngConstants.Header.IEND) break
        if (header == PngConstants.Header.ITXT && chunks.startsWith(keyword)) {
          require(result == null) { "Duplicate accessibility hierarchy" }
          result = decode(chunks)
        } else {
          chunks.skipData()
        }
      }
      result
    }

  private fun decode(chunks: PngChunkReader): ByteArray {
    require(chunks.length <= MAX_TEXT_BYTES + 1024) { "Oversized accessibility chunk" }
    val data = chunks.readData()
    val payload = Buffer().write(data, keyword.size, data.size - keyword.size)
    require(payload.readByteArray(fields.size.toLong()).contentEquals(fields)) { "Invalid accessibility iTXt fields" }
    return InflaterSource(payload, Inflater()).buffer().use { text ->
      require(!text.request(MAX_TEXT_BYTES + 1L)) { "Accessibility hierarchy exceeds 1 MiB" }
      text.readByteArray()
    }
  }

  fun mismatch(file: File, actual: String): AssertionError? {
    val message = try {
      val bytes = readText(file)
      if (bytes != null && bytes.contentEquals(actual.encodeToByteArray())) return null
      val expected = bytes?.decodeToString(throwOnInvalidSequence = true)
      when {
        expected == null -> "Missing embedded accessibility hierarchy"
        jsonAdapter.fromJson(expected) == jsonAdapter.fromJson(actual) -> return null
        else -> {
          val old = expected.lines()
          val new = actual.lines()
          val line = (0 until maxOf(old.size, new.size)).first { old.getOrNull(it) != new.getOrNull(it) }
          "Accessibility hierarchy differs at line ${line + 1}." +
            " Expected ${old.getOrNull(line)}, actual ${new.getOrNull(line)}"
        }
      }
    } catch (e: Exception) {
      return AssertionError("Invalid embedded accessibility hierarchy in $file", e)
    }
    return AssertionError("$message in $file. Run recordPaparazzi to update the PNG.")
  }
}
