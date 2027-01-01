/*
 * Copyright (C) 2023 Square, Inc.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package app.cash.paparazzi.internal.resources.base

import app.cash.paparazzi.internal.resources.ResourceSourceFile
import com.android.ide.common.rendering.api.ResourceNamespace
import com.android.resources.ResourceType
import com.android.resources.ResourceVisibility
import com.android.utils.Base128InputStream
import com.android.utils.HashCodes
import com.android.utils.XmlUtils
import java.io.IOException

/**
 * Ported from: [BasicValueResourceItem.java](https://cs.android.com/android-studio/platform/tools/base/+/18047faf69512736b8ddb1f6a6785f58d47c893f:resource-repository/main/java/com/android/resources/base/BasicValueResourceItem.java)
 *
 * Resource item representing a value resource, e.g. a string or a color.
 */
internal open class BasicValueResourceItem(
  type: ResourceType,
  name: String,
  sourceFile: ResourceSourceFile,
  visibility: ResourceVisibility,
  private val value: String?
) : BasicValueResourceItemBase(type, name, sourceFile, visibility) {
  override fun getValue() = value

  override fun equals(other: Any?): Boolean {
    if (this === other) return true
    if (!super.equals(other)) return false
    val that = other as BasicValueResourceItem
    return value == that.value
  }

  override fun hashCode(): Int {
    return HashCodes.mix(super.hashCode(), value.hashCode())
  }

  companion object {
    /**
     * Creates a [BasicValueResourceItem] by reading its contents from the given stream.
     */
    @Throws(IOException::class)
    fun deserialize(
      stream: Base128InputStream,
      resourceType: ResourceType,
      name: String,
      visibility: ResourceVisibility,
      sourceFile: ResourceSourceFile,
      resolver: ResourceNamespace.Resolver
    ): BasicValueResourceItem {
      val value = stream.readString()
      val rawXmlValue = stream.readString()
      // Studio's rendering value: its XML with <xliff:g> placeholders filled in with their
      // examples. Paparazzi renders what the device would, so it is read past and not used.
      stream.readString()
      val item = if (rawXmlValue == null) {
        BasicValueResourceItem(resourceType, name, sourceFile, visibility, value)
      } else {
        val restoredValue = restoreXliffContent(value, rawXmlValue)
        BasicTextValueResourceItem(resourceType, name, sourceFile, visibility, restoredValue, rawXmlValue)
      }
      item.namespaceResolver = resolver
      return item
    }

    /**
     * Studio stores text with each `<xliff:g>` placeholder's content replaced by `(example)`, or
     * `${id}` without an example, so its previews read naturally. A device keeps the content, such
     * as `%1$s`, and so does Paparazzi's XML loader. This puts each placeholder's content, taken
     * from the raw XML, back in place of what replaced it.
     */
    internal fun restoreXliffContent(value: String?, rawXmlValue: String): String? {
      if (value == null || !rawXmlValue.contains(XLIFF_START)) return value
      val restored = StringBuilder(value.length)
      var cursor = 0
      for (placeholder in XLIFF_PLACEHOLDER.findAll(rawXmlValue)) {
        val attributes = placeholder.groupValues[1]
        val example = attribute(attributes, ATTR_EXAMPLE)
        val id = attribute(attributes, ATTR_ID)
        val replacement = when {
          example != null -> "($example)"
          id != null && id != ATTR_ID -> "\${$id}"
          else -> continue
        }
        val at = value.indexOf(replacement, cursor)
        if (at < 0) return value
        restored.append(value, cursor, at).append(placeholder.groupValues[2])
        cursor = at + replacement.length
      }
      return restored.append(value, cursor, value.length).toString()
    }

    private fun attribute(attributes: String, name: String): String? =
      Regex("""(?:^|\s)$name="([^"]*)"""").find(attributes)?.groupValues?.get(1)?.let(XmlUtils::fromXmlAttributeValue)

    private const val XLIFF_START = "<xliff:g"
    private const val ATTR_EXAMPLE = "example"
    private const val ATTR_ID = "id"
    private val XLIFF_PLACEHOLDER = Regex("""<xliff:g([^>]*)>(.*?)</xliff:g>""", RegexOption.DOT_MATCHES_ALL)
  }
}
