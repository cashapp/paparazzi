package app.cash.paparazzi.preview.runtime

/**
 * Implemented by every preview manifest the `@Paparazzi` processor generates, one per source
 * file, and registered in `META-INF/services` so [PaparazziPreviewLocator] can find it at test
 * runtime.
 */
public interface PaparazziPreviewProvider {
  /** The `android.namespace` of the module that declares these previews. */
  public val namespace: String

  /** Identifies the source file the previews come from, unique within [namespace]. */
  public val manifestId: String

  public fun previews(): List<PaparazziPreviewData>
}
