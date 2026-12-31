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
package app.cash.paparazzi

import android.graphics.Color
import android.view.View
import app.cash.paparazzi.accessibility.AccessibilityRenderExtension
import com.android.ide.common.rendering.api.SessionParams.RenderingMode
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.awt.image.BufferedImage

class RenderAtOutputSizeTest {
  @Test
  fun `renders at the output size instead of scaling a full size render`() {
    val render = render(renderAtOutputSize = true)

    // 248dpi is the largest density at or below the thumbnail scale (480 * 1000 / 1920) that
    // maps NEXUS_5's 1080x1920 pixels to whole pixels, so the screen stays exactly 360x640dp.
    assertThat(render.densityDpi).isEqualTo(248)
    assertThat(render.screenWidthDp).isEqualTo(360)
    assertThat(render.screenHeightDp).isEqualTo(render(renderAtOutputSize = false).screenHeightDp)
    assertThat(render.frame.width to render.frame.height).isEqualTo(558 to 992)
    assertThat(render.frame.centre()).isEqualTo(Color.RED)
  }

  @Test
  fun `renders at device size and scales when disabled`() {
    val render = render(renderAtOutputSize = false)

    assertThat(render.densityDpi).isEqualTo(480)
    assertThat(render.frame.width to render.frame.height).isEqualTo(562 to 1000)
  }

  @Test
  fun `leaves content sized rendering modes alone`() {
    val render = render(renderAtOutputSize = true, renderingMode = RenderingMode.SHRINK)

    assertThat(render.densityDpi).isEqualTo(480)
  }

  @Test
  fun `leaves device resolution renders alone`() {
    val render = render(renderAtOutputSize = true, useDeviceResolution = true)

    assertThat(render.densityDpi).isEqualTo(480)
    assertThat(render.frame.width to render.frame.height).isEqualTo(1080 to 1920)
  }

  @Test
  fun `fits the accessibility legend within the output size`() {
    val render = render(renderAtOutputSize = true, renderExtensions = setOf(AccessibilityRenderExtension()))

    // The legend doubles the width, so the budget is 1000 / 2160 of 480dpi.
    assertThat(render.densityDpi).isEqualTo(220)
    assertThat(render.frame.width to render.frame.height).isEqualTo(990 to 880)
  }

  @Test
  fun `follows device and rendering mode updates`() {
    // NEXUS_4 is 768x1280 at 320dpi: 250dpi gives 600x1000 and keeps 384x640dp.
    val nexus4 = render(renderAtOutputSize = true) { it.unsafeUpdateConfig(deviceConfig = DeviceConfig.NEXUS_4) }
    assertThat(nexus4.densityDpi).isEqualTo(250)
    assertThat(nexus4.frame.width to nexus4.frame.height).isEqualTo(600 to 1000)

    val shrink = render(renderAtOutputSize = true) { it.unsafeUpdateConfig(renderingMode = RenderingMode.SHRINK) }
    assertThat(shrink.densityDpi).isEqualTo(480)
  }

  private class Render(
    val frame: BufferedImage,
    val densityDpi: Int,
    val screenWidthDp: Int,
    val screenHeightDp: Int
  )

  private fun render(
    renderAtOutputSize: Boolean,
    renderingMode: RenderingMode = RenderingMode.NORMAL,
    useDeviceResolution: Boolean = false,
    renderExtensions: Set<RenderExtension> = setOf(),
    configure: (Paparazzi) -> Unit = {}
  ): Render {
    val frames = mutableListOf<BufferedImage>()
    val handler = object : SnapshotHandler {
      override fun newFrameHandler(snapshot: Snapshot, frameCount: Int, fps: Int) =
        object : SnapshotHandler.FrameHandler {
          override fun handle(image: BufferedImage) {
            frames += image
          }

          override fun close() = Unit
        }

      override fun close() = Unit
    }
    val previous = System.getProperty(RENDER_AT_OUTPUT_SIZE)
    System.setProperty(RENDER_AT_OUTPUT_SIZE, renderAtOutputSize.toString())
    val paparazzi = Paparazzi(
      renderingMode = renderingMode,
      snapshotHandler = handler,
      renderExtensions = renderExtensions,
      useDeviceResolution = useDeviceResolution
    )
    try {
      paparazzi.setup(TestName("app.cash.paparazzi", "RenderAtOutputSizeTest", "render"))
      try {
        configure(paparazzi)
        val configuration = paparazzi.resources.configuration
        val view = View(paparazzi.context).apply { setBackgroundColor(Color.RED) }
        paparazzi.snapshot(view)
        return Render(
          frame = frames.single(),
          densityDpi = configuration.densityDpi,
          screenWidthDp = configuration.screenWidthDp,
          screenHeightDp = configuration.screenHeightDp
        )
      } finally {
        paparazzi.teardown()
      }
    } finally {
      if (previous ==
        null
      ) {
        System.clearProperty(RENDER_AT_OUTPUT_SIZE)
      } else {
        System.setProperty(RENDER_AT_OUTPUT_SIZE, previous)
      }
    }
  }

  private fun BufferedImage.centre(): Int = getRGB(width / 4, height / 2)

  private companion object {
    const val RENDER_AT_OUTPUT_SIZE = "app.cash.paparazzi.renderAtOutputSize"
  }
}
