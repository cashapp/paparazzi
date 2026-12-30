package app.cash.paparazzi.preview.processor

import com.google.devtools.ksp.processing.Dependencies
import com.google.devtools.ksp.processing.KSPLogger
import com.google.devtools.ksp.processing.Resolver
import com.google.devtools.ksp.processing.SymbolProcessor
import com.google.devtools.ksp.processing.SymbolProcessorEnvironment
import com.google.devtools.ksp.processing.SymbolProcessorProvider
import com.google.devtools.ksp.symbol.ClassKind
import com.google.devtools.ksp.symbol.KSAnnotated
import com.google.devtools.ksp.symbol.KSClassDeclaration
import com.google.devtools.ksp.symbol.KSDeclaration
import com.google.devtools.ksp.symbol.KSFunctionDeclaration
import com.google.devtools.ksp.validate
import com.squareup.kotlinpoet.ksp.writeTo
import java.io.File

public class PreviewProcessorProvider : SymbolProcessorProvider {
  override fun create(environment: SymbolProcessorEnvironment): PreviewProcessor = PreviewProcessor(environment)
}

public class PreviewProcessor(
  private val environment: SymbolProcessorEnvironment
) : SymbolProcessor {
  private val logger = environment.logger
  private var invoked = false

  override fun process(resolver: Resolver): List<KSAnnotated> {
    if (invoked) {
      // Only need a single round
      return emptyList()
    }
    invoked = true

    val allFiles = resolver.getAllFiles().toList()

    val namespace = environment.options["app.cash.paparazzi.preview.namespace"]!!

    val dependencies = Dependencies(true, *allFiles.toTypedArray())
    val isTestSourceSet = discoverVariant(namespace, dependencies).endsWith("UnitTest")

    val functions = resolver.findPaparazziFunctions()

    logger.log("found ${functions.size} function(s)")
    val generated = PaparazziPoet(logger, namespace).buildFiles(functions, isTestSourceSet)
    generated.files.forEach { file ->
      logger.log("writing file: ${file.packageName}.${file.name}.kt")
      file.writeTo(environment.codeGenerator, dependencies)
    }
    writeServiceRegistration(generated.providerClassNames, dependencies)

    return functions.filterNot { it.validate() }
  }

  /**
   * Functions annotated with `@Paparazzi`, either directly or through an annotation class that is
   * itself (transitively) annotated with it:
   *
   * ```
   * @Paparazzi
   * @Preview
   * annotation class Snapshot
   *
   * @Snapshot
   * @Composable
   * fun Button() = ...
   * ```
   *
   * [Resolver.getSymbolsWithAnnotation] only sees annotation classes declared in this module, so
   * the module's functions are also checked against annotation classes from dependencies.
   */
  private fun Resolver.findPaparazziFunctions(): List<KSFunctionDeclaration> {
    val markers = linkedSetOf<String>()
    val pending = ArrayDeque(listOf(PAPARAZZI_ANNOTATION))
    val functions = linkedSetOf<KSFunctionDeclaration>()
    while (pending.isNotEmpty()) {
      val marker = pending.removeFirst()
      if (!markers.add(marker)) continue
      getSymbolsWithAnnotation(marker).forEach { symbol ->
        when {
          symbol is KSFunctionDeclaration -> functions += symbol
          symbol is KSClassDeclaration && symbol.classKind == ClassKind.ANNOTATION_CLASS ->
            symbol.qualifiedName?.asString()?.let(pending::addLast)
        }
      }
    }

    val isMarker = MarkerMatcher(markers)
    getAllFiles()
      .flatMap { it.declarations.allFunctions() }
      .filter { function -> function !in functions && function.annotations.any { isMarker(it.declaration()) } }
      .forEach { functions += it }
    return functions.toList()
  }

  private fun Sequence<KSDeclaration>.allFunctions(): Sequence<KSFunctionDeclaration> =
    flatMap { declaration ->
      when (declaration) {
        is KSFunctionDeclaration -> sequenceOf(declaration)
        is KSClassDeclaration -> declaration.declarations.allFunctions()
        else -> emptySequence()
      }
    }

  /** Whether an annotation class is, or is transitively annotated with, one of [markers]. */
  private class MarkerMatcher(private val markers: Set<String>) {
    private val cache = mutableMapOf<String, Boolean>()

    operator fun invoke(declaration: KSDeclaration): Boolean {
      val name = declaration.qualifiedName?.asString() ?: return false
      if (name in markers) return true
      if (declaration !is KSClassDeclaration || declaration.classKind != ClassKind.ANNOTATION_CLASS) return false
      cache[name]?.let { return it }
      cache[name] = false // guards against cycles
      return declaration.annotations
        .any { invoke(it.declaration()) }
        .also { cache[name] = it }
    }
  }

  /**
   * Lists the generated providers in `META-INF/services` so `PaparazziPreviewLocator` can load
   * them with [java.util.ServiceLoader] at test runtime.
   */
  private fun writeServiceRegistration(providerClassNames: List<String>, dependencies: Dependencies) {
    if (providerClassNames.isEmpty()) return

    // An empty extension writes to KSP's resource output with the exact path.
    environment.codeGenerator
      .createNewFile(dependencies, packageName = "", fileName = SERVICE_FILE_PATH, extensionName = "")
      .bufferedWriter()
      .use { writer -> providerClassNames.sorted().forEach { writer.appendLine(it) } }
  }

  private fun discoverVariant(namespace: String, dependencies: Dependencies): String {
    environment.codeGenerator.createNewFile(dependencies, namespace, "paparazziVariant", "txt")
    val file = environment.codeGenerator.generatedFile.first()
    val fileSeparator = Regex.escape(File.separator)
    val variantNameRegex = Regex("ksp$fileSeparator(.+)${fileSeparator}resources")
    return (variantNameRegex.find(file.absolutePath)?.groups?.get(1)?.value ?: "")
      .also { file.writeText(it) }
  }

  private fun KSPLogger.log(message: String) = info("PreviewProcessor - $message")
}

private const val PAPARAZZI_ANNOTATION = "app.cash.paparazzi.annotations.Paparazzi"
