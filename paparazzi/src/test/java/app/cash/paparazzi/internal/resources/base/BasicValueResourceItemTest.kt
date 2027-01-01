package app.cash.paparazzi.internal.resources.base

import app.cash.paparazzi.internal.resources.base.BasicValueResourceItem.Companion.restoreXliffContent
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class BasicValueResourceItemTest {
  @Test
  fun `restores placeholder content that Studio replaced with its example`() {
    assertThat(
      restoreXliffContent(
        value = "Can’t access the tablet’s camera from your (Chromebook)",
        rawXmlValue = "Can’t access the tablet’s camera from your " +
          """<xliff:g id="device" example="Chromebook">%1${'$'}s</xliff:g>"""
      )
    ).isEqualTo("Can’t access the tablet’s camera from your %1\$s")
  }

  @Test
  fun `restores placeholder content that Studio replaced with its id`() {
    assertThat(
      restoreXliffContent(
        value = "(Sun) - \${end}",
        rawXmlValue = """<xliff:g id="start" example="Sun">%1${'$'}s</xliff:g> - """ +
          """<xliff:g id="end">%2${'$'}s</xliff:g>"""
      )
    ).isEqualTo("%1\$s - %2\$s")
  }

  @Test
  fun `keeps escaped markup that is part of the text`() {
    // `&lt;b>` is text in the source, so it stays in the value, while the xliff element is markup.
    assertThat(
      restoreXliffContent(
        value = "<b>\${app_name}</b> would like to send a message",
        rawXmlValue = """<b><xliff:g id="app_name">%1${'$'}s</xliff:g></b> would like to send a message"""
      )
    ).isEqualTo("<b>%1\$s</b> would like to send a message")
  }

  @Test
  fun `leaves placeholders Studio does not replace`() {
    val value = "Used %1\$s"
    assertThat(restoreXliffContent(value, """Used <xliff:g id="id">%1${'$'}s</xliff:g>""")).isEqualTo(value)
    assertThat(restoreXliffContent(value, """Used <xliff:g>%1${'$'}s</xliff:g>""")).isEqualTo(value)
  }

  @Test
  fun `leaves values without placeholders`() {
    assertThat(restoreXliffContent("Plain <b>text</b>", "Plain <b>text</b>")).isEqualTo("Plain <b>text</b>")
    assertThat(restoreXliffContent(null, """<xliff:g id="a">%s</xliff:g>""")).isNull()
  }
}
