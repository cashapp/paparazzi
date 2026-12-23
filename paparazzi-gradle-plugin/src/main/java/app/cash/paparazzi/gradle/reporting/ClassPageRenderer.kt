package app.cash.paparazzi.gradle.reporting

import org.gradle.api.internal.tasks.testing.junit.result.TestResultsProvider
import org.gradle.api.tasks.testing.TestOutputEvent
import org.gradle.internal.html.SimpleHtmlWriter
import org.gradle.internal.xml.SimpleMarkupWriter
import org.gradle.reporting.CodePanelRenderer
import java.io.IOException

internal class ClassPageRenderer(
  private val resultsProvider: TestResultsProvider,
  diffRegistryFactory: () -> Map<Pair<String, String>, List<DiffImage>>
) : PageRenderer<ClassTestResults>() {
  private val codePanelRenderer = CodePanelRenderer()
  private val imagePanelRenderer = ImagePanelRenderer()
  private val diffImages: Map<Pair<String, String>, List<DiffImage>> = diffRegistryFactory.invoke()

  @Throws(IOException::class)
  override fun renderBreadcrumbs(htmlWriter: SimpleHtmlWriter) {
    htmlWriter
      .startElement("div")
      .attribute("class", "breadcrumbs")
      .startElement("a")
      .attribute("href", results.getUrlTo(results.parent!!.parent!!))
      .characters("all").endElement()
      .characters(" > ")
      .startElement("a")
      .attribute("href", results.getUrlTo(results.packageResults))
      .characters(results.packageResults.name)
      .endElement()
      .characters(" > " + results.simpleName)
      .endElement()
  }

  @Throws(IOException::class)
  private fun renderTests(htmlWriter: SimpleHtmlWriter) {
    val writer = htmlWriter.startElement("table")
    renderTableHead(writer, determineTableHeaders())

    val methodNameColumnExists = methodNameColumnExists()

    for (test in results.testResults) {
      renderTableRow(writer, test, determineTableRow(test, methodNameColumnExists))
    }
    htmlWriter.endElement()
  }

  private fun determineTableRow(test: TestResult, methodNameColumnExists: Boolean): List<String> =
    if (methodNameColumnExists) {
      listOf(
        test.displayName,
        test.name,
        test.formattedDuration,
        test.formattedResultType
      )
    } else {
      listOf(
        test.displayName,
        test.formattedDuration,
        test.formattedResultType
      )
    }

  private fun determineTableHeaders(): List<String> =
    if (methodNameColumnExists()) {
      listOf("Test", "Method name", "Duration", "Result")
    } else {
      listOf("Test", "Duration", "Result")
    }

  @Throws(IOException::class)
  private fun renderTableHead(writer: SimpleMarkupWriter, headers: List<String>) {
    writer.startElement("thead").startElement("tr")
    for (header in headers) {
      writer.startElement("th").characters(header).endElement()
    }
    writer.endElement().endElement()
  }

  @Throws(IOException::class)
  private fun renderTableRow(writer: SimpleMarkupWriter, test: TestResult, rowCells: List<String>) {
    writer.startElement("tr")
    for (cell in rowCells) {
      writer
        .startElement("td")
        .attribute("class", test.statusClass)
        .characters(cell)
        .endElement()
    }
    writer.endElement()
  }

  private fun methodNameColumnExists(): Boolean = results.testResults.any { it.name != it.displayName }

  @Throws(IOException::class)
  override fun renderFailures(htmlWriter: SimpleHtmlWriter) {
    for (test in results.failures) {
      val testId = test.id.toString()
      htmlWriter
        .startElement("div")
        .attribute("class", "test")
        .startElement("a")
        .attribute("name", testId)
        .characters("")
        .endElement() // browsers dont understand <a name="..."/>
        .startElement("h3")
        .attribute("class", test.statusClass)
        .characters(test.displayName)
        .endElement()
      for (failure in test.failures) {
        val matchingDiffs = diffImages[results.name to test.name]
          ?: diffImages[results.name to test.displayName]
          ?: emptyList()
        for (diffImage in matchingDiffs) {
          imagePanelRenderer.render(diffImage, htmlWriter)
        }

        val message =
          if (failure.message.isNullOrBlank() && !failure.stackTrace.contains(failure.message)) {
            failure.message + System.lineSeparator() + System.lineSeparator() + failure.stackTrace
          } else {
            failure.stackTrace
          }
        codePanelRenderer.render(
          CodePanelRenderer.Data(message, "$testId-failure"),
          htmlWriter
        )
      }
      htmlWriter.endElement()
    }
  }

  override fun registerTabs() {
    addFailuresTab()
    addTab(
      "Tests",
      object : ErroringAction<SimpleHtmlWriter>() {
        @Throws(IOException::class)
        public override fun doExecute(htmlWriter: SimpleHtmlWriter) {
          renderTests(htmlWriter)
        }
      }
    )
    val classId = model.id
    var hasStdOutOutput = false
    var hasStdErrOutput = false
    resultsProvider.visitClasses { classResult ->
      if (classId == classResult.id) {
        classResult.results.forEach { testMethodResult ->
          hasStdOutOutput = hasStdOutOutput || resultsProvider.hasOutput(
            classId,
            testMethodResult.id,
            TestOutputEvent.Destination.StdOut
          )
          hasStdErrOutput = hasStdErrOutput || resultsProvider.hasOutput(
            classResult.id,
            testMethodResult.id,
            TestOutputEvent.Destination.StdErr
          )
        }
      }
    }

    if (hasStdOutOutput) {
      addTab(
        "Standard output",
        object : ErroringAction<SimpleHtmlWriter>() {
          @Throws(IOException::class)
          override fun doExecute(htmlWriter: SimpleHtmlWriter) {
            val codeId = "class-stdout"
            htmlWriter
              .startElement("span")
              .attribute("class", "code")
              .startElement("pre")
              .attribute("id", codeId)
              .characters("")
            resultsProvider.writeAllOutput(classId, TestOutputEvent.Destination.StdOut, htmlWriter)
            htmlWriter.endElement()
            addClipboardCopyButtonIfSupported(htmlWriter, codeId)
            htmlWriter.endElement()
          }
        }
      )
    }
    if (hasStdErrOutput) {
      addTab(
        "Standard error",
        object : ErroringAction<SimpleHtmlWriter>() {
          @Throws(Exception::class)
          override fun doExecute(htmlWriter: SimpleHtmlWriter) {
            val codeId = "class-stderr"
            htmlWriter
              .startElement("span")
              .attribute("class", "code")
              .startElement("pre")
              .attribute("id", codeId)
              .characters("")
            resultsProvider.writeAllOutput(classId, TestOutputEvent.Destination.StdErr, htmlWriter)
            htmlWriter.endElement()
            addClipboardCopyButtonIfSupported(htmlWriter, codeId)
            htmlWriter.endElement()
          }
        }
      )
    }
  }

  private fun addClipboardCopyButtonIfSupported(htmlWriter: SimpleHtmlWriter, codeId: String) {
    addClipboardCopyButtonMethod?.invoke(null, htmlWriter, codeId)
  }

  // Workaround for Gradle 8.x users: remove once ported to the new testing infra
  private companion object {
    // Gradle 8 does not expose HtmlWriterTools, so copy buttons are best-effort.
    val addClipboardCopyButtonMethod = runCatching {
      Class.forName("org.gradle.reporting.HtmlWriterTools").getMethod(
        "addClipboardCopyButton",
        SimpleHtmlWriter::class.java,
        String::class.java
      )
    }.getOrNull()
  }
}
