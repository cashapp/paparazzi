package app.cash.paparazzi.annotations

/**
 * Generates a snapshot test for each `@Preview` of the annotated composable.
 *
 * Annotation classes marked with `@Paparazzi` work the same way, so a custom annotation can
 * combine it with `@Preview`s.
 */
@Target(AnnotationTarget.ANNOTATION_CLASS, AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.BINARY)
public annotation class Paparazzi
