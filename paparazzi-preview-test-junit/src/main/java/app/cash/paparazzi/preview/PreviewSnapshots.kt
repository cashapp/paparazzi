package app.cash.paparazzi.preview

import android.content.res.Configuration
import android.util.DisplayMetrics
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalInspectionMode
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import app.cash.paparazzi.preview.runtime.PaparazziPreviewData
import app.cash.paparazzi.preview.runtime.PreviewData
import com.android.layoutlib.bridge.Bridge
import com.android.resources.LayoutDirection
import com.android.resources.NightMode
import com.android.resources.ScreenOrientation
import com.android.resources.UiMode
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Snapshots [preview] the way Android Studio renders it: with its `@PreviewWrapper`, its
 * `showBackground` color and [LocalInspectionMode] set.
 *
 * Configure the [Paparazzi] rule with [deviceConfig] so the device, size, font scale, uiMode and
 * locale match the `@Preview` too.
 *
 * [wrapper] wraps the preview's own `@PreviewWrapper`, e.g. to apply a theme to every preview.
 */
public fun Paparazzi.snapshot(
  preview: PaparazziPreviewData,
  name: String? = null,
  localInspectionMode: Boolean = true,
  wrapper: (@Composable (@Composable () -> Unit) -> Unit)? = null
) {
  val content: @Composable () -> Unit = when (preview) {
    is PaparazziPreviewData.Default -> preview.composable
    is PaparazziPreviewData.Provider<*> -> preview.parameterizedContent()
  }
  snapshot(name) {
    CompositionLocalProvider(LocalInspectionMode provides localInspectionMode) {
      PreviewBackground(preview.preview.backgroundColor) {
        if (wrapper != null) {
          wrapper { preview.previewWrapper(content) }
        } else {
          preview.previewWrapper(content)
        }
      }
    }
  }
}

private fun <T> PaparazziPreviewData.Provider<T>.parameterizedContent(): @Composable () -> Unit {
  val value = previewParameter.values.elementAt(previewParameter.index)
  return { composable(value) }
}

/**
 * A [DeviceConfig] matching this preview's `@Preview` arguments, based on [default].
 *
 * [default] is a Pixel 5, which is closer to Android Studio's preview size than Paparazzi's
 * default device.
 */
public fun PaparazziPreviewData.deviceConfig(default: DeviceConfig = DeviceConfig.PIXEL_5): DeviceConfig =
  preview.deviceConfig(default)

/**
 * Expands every [PaparazziPreviewData.Provider] into one entry per `@PreviewParameter` value.
 */
public fun List<PaparazziPreviewData>.flatten(): List<PaparazziPreviewData> =
  flatMap { preview ->
    when (preview) {
      is PaparazziPreviewData.Default -> listOf(preview)
      is PaparazziPreviewData.Provider<*> -> List(preview.previewParameter.values.count()) { index ->
        preview.withPreviewParameterIndex(index)
      }
    }
  }

internal fun PreviewData.deviceConfig(default: DeviceConfig): DeviceConfig {
  val config = device?.let(::deviceConfigFor) ?: default
  val dpi = config.density.dpiValue
  val screenWidth = widthDp?.toPx(dpi) ?: config.screenWidth
  val screenHeight = heightDp?.toPx(dpi) ?: config.screenHeight
  return config.copy(
    screenWidth = screenWidth,
    screenHeight = screenHeight,
    // Paparazzi swaps the dimensions to match the orientation, so a wide preview needs landscape.
    orientation = if (screenWidth > screenHeight) ScreenOrientation.LANDSCAPE else config.orientation,
    fontScale = fontScale ?: config.fontScale,
    uiMode = uiMode?.let(::uiModeFor) ?: config.uiMode,
    nightMode = uiMode?.let(::nightModeFor) ?: config.nightMode,
    locale = locale?.let(::localeQualifier) ?: config.locale,
    layoutDirection = locale?.let(::layoutDirectionFor) ?: config.layoutDirection
  )
}

/** Maps Android Studio's `@Preview(device = "id:...")` ids to Paparazzi's devices. */
internal fun deviceConfigFor(device: String): DeviceConfig? =
  when (device) {
    "id:Nexus 4" -> DeviceConfig.NEXUS_4
    "id:Nexus 5" -> DeviceConfig.NEXUS_5
    "id:Nexus 7" -> DeviceConfig.NEXUS_7
    "id:Nexus 7 2013" -> DeviceConfig.NEXUS_7_2012
    "id:Nexus 10" -> DeviceConfig.NEXUS_10
    "id:pixel_c" -> DeviceConfig.PIXEL_C
    "id:pixel" -> DeviceConfig.PIXEL
    "id:pixel_xl" -> DeviceConfig.PIXEL_XL
    "id:pixel_2" -> DeviceConfig.PIXEL_2
    "id:pixel_2_xl" -> DeviceConfig.PIXEL_2_XL
    "id:pixel_3" -> DeviceConfig.PIXEL_3
    "id:pixel_3_xl" -> DeviceConfig.PIXEL_3_XL
    "id:pixel_3a" -> DeviceConfig.PIXEL_3A
    "id:pixel_3a_xl" -> DeviceConfig.PIXEL_3A_XL
    "id:pixel_4" -> DeviceConfig.PIXEL_4
    "id:pixel_4_xl" -> DeviceConfig.PIXEL_4_XL
    "id:pixel_4a" -> DeviceConfig.PIXEL_4A
    "id:pixel_5" -> DeviceConfig.PIXEL_5
    "id:pixel_6" -> DeviceConfig.PIXEL_6
    "id:pixel_6_pro" -> DeviceConfig.PIXEL_6_PRO
    "id:pixel_6a" -> DeviceConfig.PIXEL_6A
    "id:pixel_7" -> DeviceConfig.PIXEL_7
    "id:pixel_7_pro" -> DeviceConfig.PIXEL_7_PRO
    "id:pixel_7a" -> DeviceConfig.PIXEL_7A
    "id:pixel_fold" -> DeviceConfig.PIXEL_FOLD
    "id:pixel_tablet" -> DeviceConfig.PIXEL_TABLET
    "id:pixel_8" -> DeviceConfig.PIXEL_8
    "id:pixel_8_pro" -> DeviceConfig.PIXEL_8_PRO
    "id:pixel_8a" -> DeviceConfig.PIXEL_8A
    "id:pixel_9" -> DeviceConfig.PIXEL_9
    "id:pixel_9a" -> DeviceConfig.PIXEL_9A
    "id:pixel_9_pro" -> DeviceConfig.PIXEL_9_PRO
    "id:pixel_9_pro_xl" -> DeviceConfig.PIXEL_9_PRO_XL
    "id:pixel_9_pro_fold" -> DeviceConfig.PIXEL_9_PRO_FOLD
    "id:wearos_small_round" -> DeviceConfig.WEAR_OS_SMALL_ROUND
    "id:wearos_square" -> DeviceConfig.WEAR_OS_SQUARE
    else -> null
  }

private fun uiModeFor(uiMode: Int): UiMode? =
  when (uiMode and Configuration.UI_MODE_TYPE_MASK) {
    Configuration.UI_MODE_TYPE_NORMAL -> UiMode.NORMAL
    Configuration.UI_MODE_TYPE_CAR -> UiMode.CAR
    Configuration.UI_MODE_TYPE_DESK -> UiMode.DESK
    Configuration.UI_MODE_TYPE_APPLIANCE -> UiMode.APPLIANCE
    Configuration.UI_MODE_TYPE_WATCH -> UiMode.WATCH
    Configuration.UI_MODE_TYPE_VR_HEADSET -> UiMode.VR_HEADSET
    else -> null
  }

private fun nightModeFor(uiMode: Int): NightMode? =
  when (uiMode and Configuration.UI_MODE_NIGHT_MASK) {
    Configuration.UI_MODE_NIGHT_NO -> NightMode.NOTNIGHT
    Configuration.UI_MODE_NIGHT_YES -> NightMode.NIGHT
    else -> null
  }

/** Converts a BCP 47 tag such as `en-US` to a resource qualifier such as `en-rUS`. */
private fun localeQualifier(locale: String): String =
  with(Locale.forLanguageTag(locale)) {
    if (country.isEmpty()) language else "$language-r$country"
  }

private fun layoutDirectionFor(locale: String): LayoutDirection =
  if (Bridge.isLocaleRtl(locale)) LayoutDirection.RTL else LayoutDirection.LTR

private fun Int.toPx(dpi: Int) = (this * (dpi.toFloat() / DisplayMetrics.DENSITY_DEFAULT)).roundToInt()

@Composable
private fun PreviewBackground(backgroundColor: String?, content: @Composable () -> Unit) {
  if (backgroundColor == null) {
    content()
    return
  }
  val color = Color(backgroundColor.toLong(16))
  // Sizes to the content like a Box would, without depending on compose-foundation.
  Layout(content = content, modifier = Modifier.drawBehind { drawRect(color) }) { measurables, constraints ->
    val placeables = measurables.map { it.measure(constraints.copy(minWidth = 0, minHeight = 0)) }
    val width = maxOf(constraints.minWidth, placeables.maxOfOrNull { it.width } ?: 0)
    val height = maxOf(constraints.minHeight, placeables.maxOfOrNull { it.height } ?: 0)
    layout(width, height) {
      placeables.forEach { it.place(0, 0) }
    }
  }
}
