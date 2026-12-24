package app.cash.paparazzi.preview.processor

import com.google.devtools.ksp.closestClassDeclaration
import com.google.devtools.ksp.getVisibility
import com.google.devtools.ksp.isDefault
import com.google.devtools.ksp.processing.KSPLogger
import com.google.devtools.ksp.symbol.ClassKind
import com.google.devtools.ksp.symbol.KSAnnotation
import com.google.devtools.ksp.symbol.KSFunctionDeclaration
import com.google.devtools.ksp.symbol.KSType
import com.google.devtools.ksp.symbol.KSValueParameter
import com.google.devtools.ksp.symbol.Visibility
import com.squareup.kotlinpoet.CodeBlock
import com.squareup.kotlinpoet.FileSpec
import com.squareup.kotlinpoet.buildCodeBlock

internal class PaparazziPoet(
  private val logger: KSPLogger,
  private val namespace: String
) {
  fun buildFiles(functions: List<KSFunctionDeclaration>, isTest: Boolean): GeneratedPreviews =
    if (isTest) {
      GeneratedPreviews.EMPTY
    } else if (functions.isEmpty()) {
      logger.info("No functions found with @Paparazzi annotation.")
      GeneratedPreviews.EMPTY
    } else {
      // One file (and one list property) per source file keeps every list initializer small,
      // well under the JVM's 64 KB method size limit, however many previews a module declares.
      val bySourceFile = functions.groupBy { it.sourceFileKey() }.toSortedMap()
      GeneratedPreviews(
        files = bySourceFile.map { (sourceFileKey, fileFunctions) ->
          val identifier = sourceFileKey.toIdentifier()
          buildAnnotationsFile(
            fileName = "$identifier$GENERATED_SUFFIX",
            propertyName = "${identifier.replaceFirstChar { it.lowercase() }}$GENERATED_SUFFIX",
            providerName = "$identifier$PROVIDER_SUFFIX",
            manifestId = sourceFileKey,
            functions = fileFunctions
          )
        },
        providerClassNames = bySourceFile.keys.map { "$namespace.${it.toIdentifier()}$PROVIDER_SUFFIX" }
      )
    }

  internal data class GeneratedPreviews(
    val files: List<FileSpec>,
    /** Fully qualified names of the generated providers, for the `META-INF/services` registration. */
    val providerClassNames: List<String>
  ) {
    companion object {
      val EMPTY = GeneratedPreviews(emptyList(), emptyList())
    }
  }

  private fun buildAnnotationsFile(
    fileName: String,
    propertyName: String,
    providerName: String,
    manifestId: String,
    functions: List<KSFunctionDeclaration>
  ) = FileSpec.scriptBuilder(fileName, namespace)
    .addCode(
      buildCodeBlock {
        addStatement("internal val %L = listOf<%L.PaparazziPreviewData>(", propertyName, PREVIEW_RUNTIME_PACKAGE_NAME)
        indent()

        functions.forEach { func ->
          val qualifiedName = func.qualifiedName?.asString()
          if (func.getVisibility() == Visibility.PRIVATE) {
            logger.error("$qualifiedName is private. Make it internal or public to generate a snapshot.", func)
            return@forEach
          }

          val snapshotName = func.snapshotName(namespace)
          val previewParam = func.previewParam()
          val previewWrapper = func.previewWrapper()
          func.findDistinctPreviews().forEach { preview ->
            if (previewParam != null) {
              addProvider(func, snapshotName, preview, previewParam, previewWrapper)
            } else {
              addDefault(func, snapshotName, preview, previewWrapper)
            }
          }
        }

        unindent()
        addStatement(")")
        add("\n")
        addStatement("public class %L : %L.PaparazziPreviewProvider {", providerName, PREVIEW_RUNTIME_PACKAGE_NAME)
        indent()
        addStatement("override val namespace: String = %S", namespace)
        addStatement("override val manifestId: String = %S", manifestId)
        addStatement(
          "override fun previews(): List<%L.PaparazziPreviewData> = %L",
          PREVIEW_RUNTIME_PACKAGE_NAME,
          propertyName
        )
        unindent()
        add("}")
      }
    )
    .build()

  private fun CodeBlock.Builder.addDefault(
    function: KSFunctionDeclaration,
    snapshotName: String,
    preview: PreviewModel,
    previewWrapper: PreviewWrapperModel?
  ) {
    addStatement("%L.PaparazziPreviewData.Default(", PREVIEW_RUNTIME_PACKAGE_NAME)
    indent()
    addStatement("snapshotName = %S,", snapshotName)
    addStatement("composable = { %L() },", function.callableName())
    addPreviewData(preview)
    addPreviewWrapper(previewWrapper)
    unindent()
    addStatement("),")
  }

  private fun CodeBlock.Builder.addProvider(
    function: KSFunctionDeclaration,
    snapshotName: String,
    preview: PreviewModel,
    previewParam: KSValueParameter,
    previewWrapper: PreviewWrapperModel?
  ) {
    addStatement("%L.PaparazziPreviewData.Provider(", PREVIEW_RUNTIME_PACKAGE_NAME)
    indent()
    addStatement("snapshotName = %S,", snapshotName)
    addStatement("composable = { %L(it) },", function.callableName())
    addPreviewParameterData(previewParam)
    addPreviewData(preview)
    addPreviewWrapper(previewWrapper)
    unindent()
    addStatement("),")
  }

  private fun CodeBlock.Builder.addPreviewData(preview: PreviewModel) {
    addStatement("preview = %L.PreviewData(", PREVIEW_RUNTIME_PACKAGE_NAME)
    indent()
    preview.fontScale.takeIf { it != 1f }?.let { addStatement("fontScale = %Lf,", it) }
    preview.device.takeIf { it.isNotEmpty() }?.let { addStatement("device = %S,", it) }
    preview.widthDp.takeIf { it > -1 }?.let { addStatement("widthDp = %L,", it) }
    preview.heightDp.takeIf { it > -1 }?.let { addStatement("heightDp = %L,", it) }
    preview.uiMode.takeIf { it != 0 }?.let { addStatement("uiMode = %L,", it) }
    preview.locale.takeIf { it.isNotEmpty() }?.let { addStatement("locale = %S,", it) }
    if (preview.showBackground) {
      // Android Studio ignores backgroundColor without showBackground; an unset color stays 0x0.
      addStatement("backgroundColor = %S,", preview.backgroundColor.toString(16))
    }
    unindent()
    addStatement("),")
  }

  private fun CodeBlock.Builder.addPreviewParameterData(previewParam: KSValueParameter) {
    val provider = previewParam.previewParamProvider()
    val isObject = provider.closestClassDeclaration()?.classKind == ClassKind.OBJECT
    val limit = previewParam.previewParamLimit()
    addStatement("previewParameter = %L.PreviewParameterData(", PREVIEW_RUNTIME_PACKAGE_NAME)
    indent()
    addStatement("name = %S,", previewParam.name?.asString())
    addStatement(
      "values = %L%L.values%L,",
      provider.qualifiedName?.asString(),
      if (isObject) "" else "()",
      if (limit == null) "" else ".take(${limit.coerceAtLeast(0)})"
    )
    unindent()
    addStatement("),")
  }

  private fun CodeBlock.Builder.addPreviewWrapper(previewWrapper: PreviewWrapperModel?) {
    if (previewWrapper == null) {
      addStatement("previewWrapper = { it() },")
    } else {
      addStatement(
        "previewWrapper = { content -> %L%L.Wrap(content) },",
        previewWrapper.qualifiedName,
        if (previewWrapper.isObject) "" else "()"
      )
    }
  }

  private fun KSFunctionDeclaration.snapshotName(namespace: String) =
    buildList {
      with(containingFile!!) {
        add(
          "${packageName.asString()}.${fileName.removeSuffix(".kt")}"
            .removePrefix("$namespace.")
            .replace(".", "_")
            .replace(" ", "")
        )
      }
      add(simpleName.asString())
    }.joinToString("_")

  /**
   * The source file's package-qualified base name relative to [namespace], e.g. `Previews` or
   * `feature.Previews`. Every generated file lands in the [namespace] package, so the relative
   * package keeps two `Previews.kt` files in different packages from colliding.
   */
  private fun KSFunctionDeclaration.sourceFileKey(): String =
    with(containingFile!!) {
      val baseName = fileName.removeSuffix(".kt")
      val relativePackage = packageName.asString()
        .let { if (it == namespace) "" else it.removePrefix("$namespace.") }
      if (relativePackage.isEmpty()) baseName else "$relativePackage.$baseName"
    }

  private fun String.toIdentifier() =
    replace(Regex("[^A-Za-z0-9]"), "_")
      .let { if (it.firstOrNull()?.isDigit() == true) "_$it" else it }
}

/**
 * Qualified name to call the function with, in backticks if the name has spaces
 * (e.g. ``fun `Preview in readable text`()``).
 */
private fun KSFunctionDeclaration.callableName(): String {
  val simpleName = simpleName.asString()
  val parent = qualifiedName!!.asString().removeSuffix(simpleName).removeSuffix(".")
  val name = if (simpleName.contains(" ")) "`$simpleName`" else simpleName
  return if (parent.isEmpty()) name else "$parent.$name"
}

private const val PREVIEW_RUNTIME_PACKAGE_NAME = "app.cash.paparazzi.preview.runtime"
private const val GENERATED_SUFFIX = "PaparazziPreviews"
private const val PROVIDER_SUFFIX = "PaparazziPreviewProvider"

internal const val SERVICE_FILE_PATH = "META-INF/services/$PREVIEW_RUNTIME_PACKAGE_NAME.PaparazziPreviewProvider"

internal fun KSAnnotation.isPreview() = qualifiedName() == "androidx.compose.ui.tooling.preview.Preview"
internal fun KSAnnotation.isPreviewParameter() =
  qualifiedName() == "androidx.compose.ui.tooling.preview.PreviewParameter"
internal fun KSAnnotation.isPreviewWrapper() = qualifiedName() == "androidx.compose.ui.tooling.preview.PreviewWrapper"

internal fun KSAnnotation.qualifiedName() = declaration().qualifiedName?.asString() ?: ""
internal fun KSAnnotation.declaration() = annotationType.resolve().declaration

/**
 * when the same annotations are applied higher in the tree, an endless recursive lookup can occur.
 * using a set of visited qualified names lets us break when we hit one we've already encountered
 */
internal fun Sequence<KSAnnotation>.findPreviews(visited: Set<String> = setOf()): List<KSAnnotation> {
  val annotations = toList()
  val direct = annotations.filter { it.isPreview() }
  val indirect = annotations
    .filterNot { it.isPreview() || it.qualifiedName().isEmpty() || it.qualifiedName() in visited }
    .flatMap { it.declaration().annotations.findPreviews(visited + it.qualifiedName()) }
  return direct + indirect
}

internal fun KSFunctionDeclaration.findDistinctPreviews(): List<PreviewModel> =
  annotations.findPreviews()
    .map { preview ->
      PreviewModel(
        fontScale = preview.previewArg("fontScale"),
        device = preview.previewArg("device"),
        widthDp = preview.previewArg("widthDp"),
        heightDp = preview.previewArg("heightDp"),
        uiMode = preview.previewArg("uiMode"),
        locale = preview.previewArg("locale"),
        backgroundColor = preview.previewArg("backgroundColor"),
        showBackground = preview.previewArg("showBackground")
      )
    }
    .distinct()

@Suppress("UNCHECKED_CAST")
private fun <T> KSAnnotation.previewArg(name: String): T = arguments.first { it.name?.asString() == name }.value as T

internal fun KSFunctionDeclaration.previewParam(): KSValueParameter? =
  parameters.firstOrNull { param -> param.annotations.any { it.isPreviewParameter() } }

private fun KSValueParameter.previewParamProvider() =
  (annotations.first { it.isPreviewParameter() }.arguments.first { it.name?.asString() == "provider" }.value as KSType)
    .declaration

/** `@PreviewParameter(limit = ...)`: Android Studio renders at most this many provider values. Null if not set. */
private fun KSValueParameter.previewParamLimit(): Int? =
  annotations.first { it.isPreviewParameter() }.arguments
    .firstOrNull { it.name?.asString() == "limit" }
    ?.takeUnless { it.isDefault() }
    ?.value as? Int

private fun KSFunctionDeclaration.previewWrapper(): PreviewWrapperModel? {
  val wrapperType = annotations.firstOrNull { it.isPreviewWrapper() }
    ?.arguments
    ?.firstOrNull { it.name?.asString() == "wrapper" }
    ?.value as? KSType
    ?: return null
  val declaration = wrapperType.declaration
  return PreviewWrapperModel(
    qualifiedName = declaration.qualifiedName?.asString() ?: return null,
    isObject = declaration.closestClassDeclaration()?.classKind == ClassKind.OBJECT
  )
}

internal data class PreviewModel(
  val fontScale: Float,
  val device: String,
  val widthDp: Int,
  val heightDp: Int,
  val uiMode: Int,
  val locale: String,
  val backgroundColor: Long,
  val showBackground: Boolean
)

private data class PreviewWrapperModel(
  val qualifiedName: String,
  val isObject: Boolean
)
