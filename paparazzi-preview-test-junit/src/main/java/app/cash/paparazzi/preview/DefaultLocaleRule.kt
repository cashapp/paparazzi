package app.cash.paparazzi.preview

import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement
import java.util.Locale

/**
 * Sets the JVM default locale to [locale] for the duration of a test, so code that formats with
 * [Locale.getDefault] matches the `@Preview(locale = ...)`. A `null` locale leaves it unchanged.
 */
public class DefaultLocaleRule(private val locale: String?) : TestRule {
  override fun apply(base: Statement, description: Description): Statement =
    object : Statement() {
      override fun evaluate() {
        val default = Locale.getDefault()
        try {
          locale?.let { Locale.setDefault(Locale.forLanguageTag(it)) }
          base.evaluate()
        } finally {
          Locale.setDefault(default)
        }
      }
    }
}
