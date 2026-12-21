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

/**
 * Properties of a collected accessibility element, before legend formatting.
 */
internal data class AccessibilitySemantics(
  val labels: List<String>? = null,
  val role: String? = null,
  val className: String? = null,
  val stateDescription: String? = null,
  val selected: Boolean? = null,
  val toggleableState: ToggleState? = null,
  val progress: Progress? = null,
  val editable: Boolean? = null,
  val disabled: Boolean? = null,
  val heading: Boolean? = null,
  val error: String? = null,
  val liveRegionMode: LiveRegion? = null,
  val inList: Boolean? = null,
  val onClick: Action? = null,
  val setProgress: Action? = null,
  val links: List<Link>? = null,
  val customActions: List<String>? = null
) {
  enum class ToggleState { CHECKED, UNCHECKED, INDETERMINATE }

  enum class LiveRegion { ASSERTIVE, POLITE }

  data class Progress(
    val indeterminate: Boolean,
    val current: Float? = null,
    val min: Float? = null,
    val max: Float? = null,
    val steps: Int? = null
  )

  data class Action(val label: String?)

  data class Link(val type: Type, val label: String) {
    enum class Type { URL, CLICK }
  }
}
