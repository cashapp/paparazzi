package app.cash.paparazzi

import okio.FileSystem
import okio.Path.Companion.toOkioPath
import java.io.File
import java.nio.file.Files

private val artifactNamePattern = Regex("[a-z0-9]+(?:[-_][a-z0-9]+)*")

internal fun Snapshot.jsonArtifactFile(rootDirectory: File, name: String): File {
  require(artifactNamePattern.matches(name)) { "Invalid JSON artifact name '$name'" }
  return File(rootDirectory, "artifacts/$name/${toFileName(extension = "json")}")
}

internal fun File.writeArtifactText(content: String) {
  Files.createDirectories(parentFile.toPath())
  val tempFile = File.createTempFile("artifact-", ".tmp", parentFile)
  try {
    tempFile.writeText(content)
    FileSystem.SYSTEM.atomicMove(tempFile.toOkioPath(), toOkioPath())
  } finally {
    tempFile.delete()
  }
}
