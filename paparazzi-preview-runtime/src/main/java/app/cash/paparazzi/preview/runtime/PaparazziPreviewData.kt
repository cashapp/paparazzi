package app.cash.paparazzi.preview.runtime

import androidx.compose.runtime.Composable

/**
 * A composable annotated with `@Paparazzi`, captured from one of its `@Preview` annotations.
 *
 * [Default] is a composable without parameters, [Provider] is a composable that takes a
 * `@PreviewParameter`.
 */
public sealed interface PaparazziPreviewData {
  public val snapshotName: String
  public val preview: PreviewData
  public val previewWrapper: @Composable (@Composable () -> Unit) -> Unit

  public data class Default(
    override val snapshotName: String,
    override val preview: PreviewData,
    val composable: @Composable () -> Unit,
    override val previewWrapper: @Composable (@Composable () -> Unit) -> Unit
  ) : PaparazziPreviewData {
    override fun toString(): String =
      listOf(snapshotName, preview.toString())
        .filter { it.isNotEmpty() }
        .joinToString(",")
  }

  public data class Provider<T>(
    override val snapshotName: String,
    override val preview: PreviewData,
    val composable: @Composable (T) -> Unit,
    val previewParameter: PreviewParameterData<T>,
    override val previewWrapper: @Composable (@Composable () -> Unit) -> Unit
  ) : PaparazziPreviewData {
    override fun toString(): String =
      listOf(snapshotName, preview.toString(), previewParameter.toString())
        .filter { it.isNotEmpty() }
        .joinToString(",")

    public fun withPreviewParameterIndex(index: Int): Provider<T> =
      copy(previewParameter = previewParameter.copy(index = index))
  }
}

/**
 * The `@Preview` arguments that affect rendering. `null` means the argument was not set.
 *
 * [backgroundColor] is set only when `showBackground` is true, and is `"0"` (0x0) if
 * `backgroundColor` was not set.
 */
public data class PreviewData(
  val fontScale: Float? = null,
  val device: String? = null,
  val widthDp: Int? = null,
  val heightDp: Int? = null,
  val uiMode: Int? = null,
  val locale: String? = null,
  val backgroundColor: String? = null
) {
  override fun toString(): String =
    buildList {
      fontScale?.let { add(fontScaleName(it)) }
      uiMode?.let { mode ->
        lightDarkName(mode)?.let(::add)
        uiModeTypeName(mode)?.let(::add)
      }
      device?.let { add(it.substringAfterLast(":").replace(" ", "_")) }
      widthDp?.let { add("w_$it") }
      heightDp?.let { add("h_$it") }
      locale?.let(::add)
      backgroundColor?.let { add("bg_$it") }
    }.joinToString(",")
}

/**
 * The values of a `@PreviewParameter`, with [index] selecting the value to render.
 */
public data class PreviewParameterData<T>(
  val name: String,
  val values: Sequence<T>,
  val index: Int = 0
) {
  override fun toString(): String = "$name$index"
}

/**
 * Mirrors the font scale names offered by Android Studio's preview picker.
 */
private fun fontScaleName(fontScale: Float): String =
  when (fontScale) {
    0.85f -> "SMALL"
    1f -> "DEFAULT"
    1.15f -> "LARGE"
    1.3f -> "LARGEST"
    else -> "fs_$fontScale"
  }

private fun lightDarkName(uiMode: Int): String? =
  when (uiMode and UI_MODE_NIGHT_MASK) {
    UI_MODE_NIGHT_NO -> "Light"
    UI_MODE_NIGHT_YES -> "Dark"
    else -> null
  }

private fun uiModeTypeName(uiMode: Int): String? =
  when (uiMode and UI_MODE_TYPE_MASK) {
    UI_MODE_TYPE_NORMAL -> "Normal"
    UI_MODE_TYPE_DESK -> "Desk"
    UI_MODE_TYPE_CAR -> "Car"
    UI_MODE_TYPE_APPLIANCE -> "Appliance"
    UI_MODE_TYPE_WATCH -> "Watch"
    UI_MODE_TYPE_VR_HEADSET -> "VR_Headset"
    else -> null
  }

// Copied from android.content.res.Configuration so this module stays free of an Android dependency.
private const val UI_MODE_TYPE_MASK = 0x0f
private const val UI_MODE_TYPE_NORMAL = 0x01
private const val UI_MODE_TYPE_DESK = 0x02
private const val UI_MODE_TYPE_CAR = 0x03
private const val UI_MODE_TYPE_APPLIANCE = 0x05
private const val UI_MODE_TYPE_WATCH = 0x06
private const val UI_MODE_TYPE_VR_HEADSET = 0x07
private const val UI_MODE_NIGHT_MASK = 0x30
private const val UI_MODE_NIGHT_NO = 0x10
private const val UI_MODE_NIGHT_YES = 0x20
