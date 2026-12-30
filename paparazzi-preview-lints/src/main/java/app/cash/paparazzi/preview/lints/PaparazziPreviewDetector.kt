package app.cash.paparazzi.preview.lints

import com.android.tools.lint.client.api.UElementHandler
import com.android.tools.lint.detector.api.Category
import com.android.tools.lint.detector.api.Detector
import com.android.tools.lint.detector.api.Implementation
import com.android.tools.lint.detector.api.Issue
import com.android.tools.lint.detector.api.JavaContext
import com.android.tools.lint.detector.api.Scope
import com.android.tools.lint.detector.api.Severity
import com.android.tools.lint.detector.api.SourceCodeScanner
import com.intellij.psi.PsiClass
import org.jetbrains.uast.UAnnotation
import org.jetbrains.uast.UClass
import org.jetbrains.uast.UElement
import org.jetbrains.uast.UMethod
import org.jetbrains.uast.UastFacade
import org.jetbrains.uast.UastVisibility

public class PaparazziPreviewDetector : Detector(), SourceCodeScanner {
  override fun getApplicableUastTypes(): List<Class<out UElement>> = listOf(UMethod::class.java)

  override fun createUastHandler(context: JavaContext): UElementHandler =
    object : UElementHandler() {
      override fun visitMethod(node: UMethod) {
        // @Paparazzi directly, or a custom annotation class that is (transitively) marked with it.
        val paparazziAnnotation = node.uAnnotations
          .firstOrNull { it.isOrMetaAnnotatedWith(setOf(PAPARAZZI_ANNOTATION)) }
          ?: return
        check(context, node, paparazziAnnotation)
      }
    }

  private fun check(context: JavaContext, annotatedMethod: UMethod, element: UAnnotation) {
    val annotatedMethodName = annotatedMethod.name
    val hasComposable = annotatedMethod.uAnnotations.any { it.qualifiedName == COMPOSABLE_ANNOTATION }
    if (!hasComposable) {
      context.report(
        issue = COMPOSABLE_NOT_DETECTED,
        scope = element,
        location = context.getLocation(element),
        message = "$annotatedMethodName is not annotated with @Composable."
      )
    }

    val hasPreview = annotatedMethod.uAnnotations.any {
      it.isOrMetaAnnotatedWith(setOf(PREVIEW_ANNOTATION, PREVIEW_CONTAINER_ANNOTATION))
    }
    if (!hasPreview) {
      context.report(
        issue = PREVIEW_NOT_DETECTED,
        scope = element,
        location = context.getLocation(element),
        message = "$annotatedMethodName is not annotated with @Preview."
      )
    }

    if (annotatedMethod.visibility == UastVisibility.PRIVATE) {
      context.report(
        issue = PRIVATE_PREVIEW_DETECTED,
        scope = element,
        location = context.getLocation(element),
        message = "$annotatedMethodName is private. Make it internal or public to generate a snapshot."
      )
    }
  }

  /**
   * Whether this annotation is one of [targets], or its class is annotated with one of them at any
   * depth. [visited] guards against cycles such as `@Target` and `@Retention`.
   */
  private fun UAnnotation.isOrMetaAnnotatedWith(
    targets: Set<String>,
    visited: MutableSet<String> = mutableSetOf()
  ): Boolean {
    val name = qualifiedName ?: return false
    if (name in targets) return true
    if (!visited.add(name)) return false
    val annotationClass = resolve() ?: return false
    val uClass = UastFacade.convertElementWithParent(annotationClass.navigationElement, UClass::class.java) as? UClass
    return uClass?.uAnnotations?.any { it.isOrMetaAnnotatedWith(targets, visited) }
      ?: annotationClass.isOrMetaAnnotatedWith(targets, visited)
  }

  /** Fallback for compiled annotation classes that UAST can't convert. */
  private fun PsiClass.isOrMetaAnnotatedWith(targets: Set<String>, visited: MutableSet<String>): Boolean =
    modifierList?.annotations.orEmpty().any { annotation ->
      val name = annotation.qualifiedName
      when {
        name == null -> false
        name in targets -> true
        !visited.add(name) -> false
        else -> annotation.resolveAnnotationType()?.isOrMetaAnnotatedWith(targets, visited) == true
      }
    }

  internal companion object {
    private const val PAPARAZZI_ANNOTATION = "app.cash.paparazzi.annotations.Paparazzi"
    private const val COMPOSABLE_ANNOTATION = "androidx.compose.runtime.Composable"
    private const val PREVIEW_ANNOTATION = "androidx.compose.ui.tooling.preview.Preview"

    // Compiled annotation classes that repeat @Preview carry this container instead.
    private const val PREVIEW_CONTAINER_ANNOTATION = "androidx.compose.ui.tooling.preview.Preview.Container"

    val COMPOSABLE_NOT_DETECTED: Issue = Issue.create(
      id = "ComposableAnnotationNotFound",
      briefDescription = "Composable Annotation not found",
      explanation = "Paparazzi Previews require a @Composable annotation to be applied.",
      category = Category.CUSTOM_LINT_CHECKS,
      priority = 10,
      severity = Severity.ERROR,
      implementation = Implementation(
        PaparazziPreviewDetector::class.java,
        Scope.JAVA_FILE_SCOPE,
        Scope.JAVA_FILE_SCOPE
      )
    )

    val PREVIEW_NOT_DETECTED: Issue = Issue.create(
      id = "PreviewAnnotationNotFound",
      briefDescription = "Preview Annotation not found",
      explanation = "Paparazzi Previews require a @Preview annotation to be applied.",
      category = Category.CUSTOM_LINT_CHECKS,
      priority = 10,
      severity = Severity.ERROR,
      implementation = Implementation(
        PaparazziPreviewDetector::class.java,
        Scope.JAVA_FILE_SCOPE,
        Scope.JAVA_FILE_SCOPE
      )
    )

    val PRIVATE_PREVIEW_DETECTED: Issue = Issue.create(
      id = "PrivatePreviewDetected",
      briefDescription = "@Preview of private Composable detected",
      explanation = "Paparazzi Previews does not support private Composables.",
      category = Category.CUSTOM_LINT_CHECKS,
      priority = 10,
      severity = Severity.ERROR,
      implementation = Implementation(
        PaparazziPreviewDetector::class.java,
        Scope.JAVA_FILE_SCOPE,
        Scope.JAVA_FILE_SCOPE
      )
    )
  }
}
