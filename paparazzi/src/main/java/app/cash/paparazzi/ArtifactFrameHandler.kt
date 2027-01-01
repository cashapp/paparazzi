package app.cash.paparazzi

import java.awt.image.BufferedImage

internal interface ArtifactFrameHandler {
  // The name identifies the artifact type and is used as a directory name.
  // Render the optional diagnostic synchronously, while the captured frame is still available.
  fun handleJsonArtifact(name: String, content: String, failureImage: (() -> BufferedImage)? = null)
}
