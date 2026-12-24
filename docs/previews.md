# Preview Snapshots

Paparazzi can generate snapshot tests for Compose `@Preview`s that you mark with `@Paparazzi`.

## Setup

Apply the [KSP](https://github.com/google/ksp) plugin next to Paparazzi:

```groovy
plugins {
  id 'com.android.library'
  id 'com.google.devtools.ksp'
  id 'app.cash.paparazzi'
}
```

Then enable preview snapshots in `gradle.properties`:

```properties
app.cash.paparazzi.preview.enabled=true
```

The plugin adds the `@Paparazzi` annotation, the KSP processor and the test helpers. For each
variant it also generates a `PreviewTests` class in the module's namespace. Kotlin
Multiplatform projects are not supported.

## Marking previews

```kotlin
@Paparazzi
@Preview
@Preview(name = "Dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
fun ButtonPreview() {
  Button()
}
```

Paparazzi takes one snapshot per `@Preview`, including the ones in multipreview annotations.
Each snapshot uses the preview's `device`, `widthDp`, `heightDp`, `fontScale`, `uiMode` and
`locale`, and the `backgroundColor` when `showBackground` is set. Right-to-left locales render
right-to-left.

`@PreviewParameter` previews take one snapshot per value, up to the annotation's `limit`, and
`@PreviewWrapper` wraps the snapshot the same way it wraps the preview in Android Studio.

`@Paparazzi` also works on annotation classes, including ones from other modules:

```kotlin
@Paparazzi
@Preview(name = "Light")
@Preview(name = "Dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
annotation class ThemeSnapshots
```

Previews must be `internal` or `public`.

## Running

The generated tests run with the usual tasks:

```shell
./gradlew recordPaparazziDebug
./gradlew verifyPaparazziDebug
```

A module only snapshots the previews it declares. Its dependencies' previews are snapshotted by
their own tests.

## Accessibility snapshots

To also generate `PreviewAccessibilityTests`, which render each preview with
[`AccessibilityRenderExtension`](accessibility.md):

```properties
app.cash.paparazzi.preview.accessibilityTests=true
```

These tests skip `@PreviewParameter` previews unless you also set:

```properties
app.cash.paparazzi.preview.accessibilityTests.includePreviewParameters=true
```

## Custom tests

To use your own `Paparazzi` configuration, load the previews with `PaparazziPreviewLocator` and
snapshot them with the helpers from `paparazzi-preview-test-junit`:

```kotlin
@RunWith(Parameterized::class)
class ThemedPreviewTests(private val preview: PaparazziPreviewData) {
  @get:Rule
  val paparazzi = Paparazzi(deviceConfig = preview.deviceConfig())

  @Test
  fun preview() {
    paparazzi.snapshot(preview) { content -> MyTheme { content() } }
  }

  companion object {
    @JvmStatic
    @Parameterized.Parameters(name = "{0}")
    fun data() = PaparazziPreviewLocator.previews(namespace = "com.example.feature").flatten()
  }
}
```
