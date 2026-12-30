package app.cash.paparazzi.preview.processor

import com.google.devtools.ksp.processing.Dependencies
import com.google.devtools.ksp.processing.KSPLogger
import com.google.devtools.ksp.processing.Resolver
import com.google.devtools.ksp.processing.SymbolProcessor
import com.google.devtools.ksp.processing.SymbolProcessorEnvironment
import com.google.devtools.ksp.processing.SymbolProcessorProvider
import com.google.devtools.ksp.symbol.KSAnnotated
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

    val functions = resolver.getSymbolsWithAnnotation("app.cash.paparazzi.annotations.Paparazzi")
      .filterIsInstance<KSFunctionDeclaration>()
      .toList()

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
