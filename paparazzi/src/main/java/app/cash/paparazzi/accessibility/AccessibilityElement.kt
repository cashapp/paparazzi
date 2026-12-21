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
package app.cash.paparazzi.accessibility

import android.graphics.Rect
import android.os.ext.util.SdkLevel
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK
import android.widget.Checkable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.LiveRegionMode.Companion.Assertive
import androidx.compose.ui.semantics.LiveRegionMode.Companion.Polite
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsConfiguration
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.LinkAnnotation
import app.cash.paparazzi.accessibility.AccessibilitySemantics.Action
import app.cash.paparazzi.accessibility.AccessibilitySemantics.Link
import app.cash.paparazzi.accessibility.AccessibilitySemantics.LiveRegion
import app.cash.paparazzi.accessibility.AccessibilitySemantics.Progress
import app.cash.paparazzi.accessibility.AccessibilitySemantics.ToggleState

internal data class AccessibilityElement(
  val id: String,
  val displayBounds: Rect,
  // Assigned during collection so neighbor references can distinguish elements with the same id.
  val traversalId: String? = null,
  val beforeElementId: String? = null,
  val afterElementId: String? = null,
  val semantics: AccessibilitySemantics = AccessibilitySemantics(),
  // Keep the unmerged sources so the legend retains its descendant-first ordering.
  val unmergedElements: List<AccessibilityElement> = emptyList()
) {
  val legendText: String
    get() {
      if (unmergedElements.isNotEmpty()) {
        return unmergedElements.joinToString(", ") { it.legendText }
      }

      return with(semantics) {
        val textList = listOfNotNull(
          stateDescription,
          selected?.let { if (it) SELECTED_LABEL else UNSELECTED_LABEL },
          toggleableState?.let {
            val state = when (it) {
              ToggleState.CHECKED -> CHECKED_LABEL
              ToggleState.UNCHECKED -> UNCHECKED_LABEL
              ToggleState.INDETERMINATE -> INDETERMINATE_LABEL
            }
            "$TOGGLEABLE_LABEL: $state"
          },
          progress?.let {
            if (it.indeterminate) {
              "$PROGRESS_LABEL: $INDETERMINATE_LABEL"
            } else {
              val progressPercent = (checkNotNull(it.current) / checkNotNull(it.max) * 100).toInt()
              "$PROGRESS_LABEL: $progressPercent%"
            }
          },
          setProgress?.let { action -> action.label?.let { "$SET_PROGRESS_LABEL: $it" } ?: ADJUSTABLE_LABEL },
          labels?.joinToString(", "),
          role,
          EDITABLE_LABEL.takeIf { editable == true },
          DISABLED_LABEL.takeIf { disabled == true },
          onClick?.label?.let { "$ON_CLICK_LABEL: $it" },
          HEADING_LABEL.takeIf { heading == true },
          error,
          liveRegionMode?.let {
            val mode = when (it) {
              LiveRegion.ASSERTIVE -> LIVE_REGION_ASSERTIVE_LABEL
              LiveRegion.POLITE -> LIVE_REGION_POLITE_LABEL
            }
            "$LIVE_REGION_LABEL: $mode"
          },
          links?.joinToString(", ") {
            val prefix = if (it.type == Link.Type.URL) URL_ACTION_LABEL else CLICK_ACTION_LABEL
            "$prefix: ${it.label}"
          },
          customActions?.joinToString(", ") { "$CUSTOM_ACTION_LABEL: $it" }
        )
        if (textList.isEmpty()) return ""
        (textList + IN_LIST_LABEL.takeIf { inList == true }).filterNotNull().joinToString(", ").replaceLineBreaks()
      }
    }

  val color = RenderSettings.getColor(id)

  companion object {
    fun fromView(view: View, displayBounds: Rect): AccessibilityElement? {
      val element = view.toViewElement(displayBounds) ?: return null
      return element.copy(id = "${view::class.simpleName}(${element.legendText})")
    }

    fun fromSemanticsNode(
      node: SemanticsNode,
      displayBounds: Rect,
      unmergedNodes: List<SemanticsNode>?
    ): AccessibilityElement? {
      val unmergedNode = if (node.config.isMergingSemanticsOfDescendants) {
        unmergedNodes?.firstOrNull { it.id == node.id }
      } else {
        null
      }

      if (unmergedNode != null) {
        val legendElementsByNodeId = mutableMapOf<Int, AccessibilityElement>()
        var mergedConfig = SemanticsConfiguration()
        for (source in unmergedNode.findAllUnmergedNodes(parentFirst = true)) {
          val element = source.toSemanticsElement(displayBounds) ?: continue
          if (element.legendText.isNotBlank()) {
            legendElementsByNodeId[source.id] = element
            // Copy the parent's properties directly. Descendant properties can have different
            // merge policies (for example, a child's role is not inherited).
            if (source.id == unmergedNode.id) {
              mergedConfig = source.config.copy()
            } else {
              source.config.forEach { (key, value) -> mergedConfig.mergeProperty(key, value) }
            }
          } else if (element.semantics.onClick != null) {
            // An unlabeled click contributes semantics even when its source has no legend entry.
            mergedConfig.mergeProperty(SemanticsActions.OnClick, source.config[SemanticsActions.OnClick])
          }
        }
        if (legendElementsByNodeId.isEmpty()) return null

        val unmergedElements = unmergedNode.findAllUnmergedNodes().mapNotNull { legendElementsByNodeId[it.id] }
        val element = (node.toSemanticsElement(displayBounds, mergedConfig) ?: AccessibilityElement("", displayBounds))
          .copy(unmergedElements = unmergedElements)
        return element.copy(
          // SemanticsNode.id is backed by AtomicInteger and is not guaranteed consistent across runs.
          id = element.legendText
        )
      }

      val element = node.toSemanticsElement(displayBounds)?.takeIf { it.legendText.isNotBlank() } ?: return null
      return element.copy(
        // SemanticsNode.id is backed by AtomicInteger and is not guaranteed consistent across runs.
        id = element.legendText
      )
    }

    private fun View.toViewElement(displayBounds: Rect): AccessibilityElement? {
      val nodeInfo = createAccessibilityNodeInfo()
      onInitializeAccessibilityNodeInfo(nodeInfo)

      val parentView = parent as? View
      val inList = if (parentView != null && parentView.isImportantForAccessibility) {
        // The parent's node has to be sourced from the parent: an attached ViewGroup adds each of
        // its children to the node it initializes, and Android rejects - and logs - adding the
        // node's own source as its child.
        parentView.createAccessibilityNodeInfo().collectionInfo?.let { true }
      } else {
        null
      }

      val element = AccessibilityElement(
        id = "",
        displayBounds = displayBounds,
        semantics = AccessibilitySemantics(
          labels = (iterableTextForAccessibility ?: contentDescription)?.let { listOf(it.toString()) },
          className = nodeInfo.className?.toString(),
          stateDescription = if (SdkLevel.isAtLeastR()) stateDescription?.toString() else null,
          selected = true.takeIf { isSelected },
          toggleableState = (this as? Checkable)?.let {
            if (it.isChecked) ToggleState.CHECKED else ToggleState.UNCHECKED
          },
          editable = true.takeIf { nodeInfo.isEditable },
          disabled = true.takeIf { !isEnabled },
          heading = true.takeIf { SdkLevel.isAtLeastR() && isAccessibilityHeading },
          liveRegionMode = when (accessibilityLiveRegion) {
            View.ACCESSIBILITY_LIVE_REGION_ASSERTIVE -> LiveRegion.ASSERTIVE
            View.ACCESSIBILITY_LIVE_REGION_POLITE -> LiveRegion.POLITE
            else -> null
          },
          inList = inList,
          onClick = nodeInfo.actionList.firstOrNull { it.id == ACTION_CLICK.id }?.let { Action(label = null) },
          customActions = computeCustomActions()
        )
      )

      return element.takeIf { it.legendText.isNotBlank() }
    }

    private fun SemanticsNode.toSemanticsElement(
      displayBounds: Rect,
      config: SemanticsConfiguration = this.config
    ): AccessibilityElement? {
      val hiddenFromAccessibility =
        config.getOrNull(SemanticsProperties.InvisibleToUser) != null ||
          config.getOrNull(SemanticsProperties.HideFromAccessibility) != null
      val hasZeroAlphaModifier = layoutInfo.getModifierInfo().any {
        // We don't get direct access to an alpha field but we can inspect the modifiers and see if
        // a modifier of 0f was applied to the node.
        it.modifier == Modifier.alpha(0f)
      }
      if (hiddenFromAccessibility || hasZeroAlphaModifier) {
        return null
      }

      val stateDescription = config.getOrNull(SemanticsProperties.StateDescription)
      val role = config.getOrNull(SemanticsProperties.Role)
      val selected = if (stateDescription != null && role != Role.Tab) {
        // Compose reports selection as a state description, which a set one replaces. Tabs report
        // it as AccessibilityNodeInfo.isSelected instead, so TalkBack reads both.
        null
      } else {
        config.getOrNull(SemanticsProperties.Selected)
      }
      val text = config.getOrNull(SemanticsProperties.Text)
      val labels = config.getOrNull(SemanticsProperties.ContentDescription)
        ?: text?.map { it.text }
        ?: config.getOrNull(SemanticsProperties.EditableText)?.let { listOf(it.text) }
      val disabled = true.takeIf { config.getOrNull(SemanticsProperties.Disabled) != null }
      val onClick = if (disabled != true) config.getOrNull(SemanticsActions.OnClick)?.let { Action(it.label) } else null
      val progress = config.getOrNull(SemanticsProperties.ProgressBarRangeInfo)?.let {
        if (it == ProgressBarRangeInfo.Indeterminate) {
          Progress(indeterminate = true)
        } else {
          Progress(
            indeterminate = false,
            current = it.current,
            min = it.range.start,
            max = it.range.endInclusive,
            steps = it.steps
          )
        }
      }
      val links = text?.flatMap { annotatedString ->
        annotatedString.getLinkAnnotations(start = 0, end = annotatedString.text.length).map {
          val type = if (it.item is LinkAnnotation.Url) Link.Type.URL else Link.Type.CLICK
          Link(type, annotatedString.text.substring(it.start, it.end))
        }
      }?.takeIf { it.isNotEmpty() }

      return AccessibilityElement(
        id = "",
        displayBounds = displayBounds,
        semantics = AccessibilitySemantics(
          labels = labels,
          role = role?.toString(),
          stateDescription = stateDescription,
          selected = selected,
          toggleableState = when (config.getOrNull(SemanticsProperties.ToggleableState)) {
            ToggleableState.On -> ToggleState.CHECKED
            ToggleableState.Off -> ToggleState.UNCHECKED
            ToggleableState.Indeterminate -> ToggleState.INDETERMINATE
            null -> null
          },
          progress = progress,
          editable = true.takeIf { config.getOrNull(SemanticsProperties.IsEditable) == true },
          disabled = disabled,
          heading = true.takeIf { config.getOrNull(SemanticsProperties.Heading) != null },
          error = config.getOrNull(SemanticsProperties.Error),
          liveRegionMode = when (config.getOrNull(SemanticsProperties.LiveRegion)) {
            Assertive -> LiveRegion.ASSERTIVE
            Polite -> LiveRegion.POLITE
            else -> null
          },
          inList = parent?.config?.getOrNull(SemanticsProperties.CollectionInfo)?.let { true },
          onClick = onClick,
          setProgress = config.getOrNull(SemanticsActions.SetProgress)?.let { Action(it.label) },
          links = links,
          customActions = config.getOrNull(SemanticsActions.CustomActions)?.map { it.label }
        )
      )
    }

    private fun SemanticsConfiguration.mergeProperty(key: SemanticsPropertyKey<*>, value: Any?) {
      @Suppress("UNCHECKED_CAST")
      val typedKey = key as SemanticsPropertyKey<Any?>
      val mergedValue = typedKey.merge(getOrNull(typedKey), value) ?: return
      this[typedKey] = mergedValue
    }

    private fun SemanticsNode.findAllUnmergedNodes(parentFirst: Boolean = false): List<SemanticsNode> {
      if (config.isClearingSemantics) {
        // Semantics information is already set on parent semantic node where `clearAndSetSemantics` is called.
        // No need to iterate through children.
        return listOf(this)
      }

      return buildList {
        if (parentFirst) add(this@findAllUnmergedNodes)
        addAll(
          children
            .filter { !it.config.isMergingSemanticsOfDescendants }
            .flatMap { it.findAllUnmergedNodes(parentFirst) }
        )
        if (!parentFirst) add(this@findAllUnmergedNodes)
      }
    }

    private fun View.computeCustomActions(): List<String>? {
      if (!SdkLevel.isAtLeastR()) return null
      val nodeInfo = createAccessibilityNodeInfo()
      accessibilityDelegate?.onInitializeAccessibilityNodeInfo(this, nodeInfo)
      return nodeInfo.actionList
        .filter { it.id > 0 }
        .mapNotNull { it.label?.toString() }
        .takeIf { it.isNotEmpty() }
    }

    private const val ON_CLICK_LABEL = "<on-click>"
    private const val DISABLED_LABEL = "<disabled>"
    private const val TOGGLEABLE_LABEL = "<toggleable>"
    private const val SELECTED_LABEL = "<selected>"
    private const val UNSELECTED_LABEL = "<unselected>"
    private const val HEADING_LABEL = "<heading>"
    private const val CHECKED_LABEL = "checked"
    private const val UNCHECKED_LABEL = "not checked"
    private const val INDETERMINATE_LABEL = "indeterminate"
    private const val PROGRESS_LABEL = "<progress>"
    private const val SET_PROGRESS_LABEL = "<set-progress>"
    private const val ADJUSTABLE_LABEL = "<adjustable>"
    private const val URL_ACTION_LABEL = "<url-action>"
    private const val CLICK_ACTION_LABEL = "<click-action>"
    private const val CUSTOM_ACTION_LABEL = "<custom-action>"
    private const val LIVE_REGION_LABEL = "<live-region>"
    private const val LIVE_REGION_ASSERTIVE_LABEL = "assertive"
    private const val LIVE_REGION_POLITE_LABEL = "polite"
    private const val EDITABLE_LABEL = "<editable>"
    private const val IN_LIST_LABEL = "<in-list>"
  }
}

private fun String.replaceLineBreaks() =
  replace("\n", "\\n")
    .replace("\r", "\\r")
    .replace("\t", "\\t")
