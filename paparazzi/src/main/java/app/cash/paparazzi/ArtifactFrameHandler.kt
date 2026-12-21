package app.cash.paparazzi

internal fun interface ArtifactFrameHandler {
  // The name identifies the artifact type and is used as a directory name.
  fun handleJsonArtifact(name: String, content: String)
}
