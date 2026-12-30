/*
 * Copyright (C) 2019 Square, Inc.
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
package app.cash.paparazzi

import android.animation.AnimationHandler
import android.content.Context
import android.content.res.Resources
import android.graphics.Bitmap
import android.os.Handler
import android.os.Handler_Delegate
import android.os.Looper_Accessor
import android.os.SystemClock_Delegate
import android.util.AttributeSet
import android.util.DisplayMetrics
import android.util.SparseArray
import android.view.BridgeInflater
import android.view.Choreographer
import android.view.Choreographer_Delegate
import android.view.LayoutInflater
import android.view.View
import android.view.View.NO_ID
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams
import android.view.animation.AnimationUtils
import androidx.activity.setViewTreeOnBackPressedDispatcherOwner
import androidx.annotation.LayoutRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Recomposer
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.WindowRecomposerPolicy
import androidx.compose.ui.platform.createLifecycleAwareWindowRecomposer
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import app.cash.paparazzi.accessibility.AccessibilityRenderExtension
import app.cash.paparazzi.agent.InterceptorRegistrar
import app.cash.paparazzi.internal.ImageUtils
import app.cash.paparazzi.internal.PaparazziCallback
import app.cash.paparazzi.internal.PaparazziLifecycleOwner
import app.cash.paparazzi.internal.PaparazziLogger
import app.cash.paparazzi.internal.PaparazziOnBackPressedDispatcherOwner
import app.cash.paparazzi.internal.PaparazziSavedStateRegistryOwner
import app.cash.paparazzi.internal.Renderer
import app.cash.paparazzi.internal.SessionParamsBuilder
import app.cash.paparazzi.internal.interceptors.EditModeInterceptor
import app.cash.paparazzi.internal.layoutlib.LayoutlibPatch
import app.cash.paparazzi.internal.layoutlib.RenderSizingState
import app.cash.paparazzi.internal.parsers.LayoutPullParser
import com.android.ide.common.rendering.api.RenderSession
import com.android.ide.common.rendering.api.Result
import com.android.ide.common.rendering.api.Result.Status.ERROR_UNKNOWN
import com.android.ide.common.rendering.api.SessionParams
import com.android.ide.common.rendering.api.SessionParams.RenderingMode
import com.android.ide.common.rendering.api.SessionParams.RenderingMode.SizeAction
import com.android.internal.lang.System_Delegate
import com.android.layoutlib.bridge.Bridge
import com.android.layoutlib.bridge.BridgeRenderSession
import com.android.layoutlib.bridge.SessionInteractiveData
import com.android.layoutlib.bridge.impl.RenderAction
import com.android.layoutlib.bridge.impl.RenderSessionImpl
import com.android.layoutlib.bridge.util.ChoreographerCallbacks
import com.android.resources.ScreenRound
import com.android.tools.idea.validator.LayoutValidator
import com.android.tools.idea.validator.ValidatorData.Level
import com.android.tools.idea.validator.ValidatorData.Policy
import com.android.tools.idea.validator.ValidatorData.Type
import net.bytebuddy.agent.ByteBuddyAgent
import java.awt.Dimension
import java.awt.geom.Ellipse2D
import java.awt.image.BufferedImage
import java.util.EnumSet
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.android.asCoroutineDispatcher

@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
public class PaparazziSdk @JvmOverloads constructor(
  private val environment: Environment = detectEnvironment(),
  private val deviceConfig: DeviceConfig = DeviceConfig.NEXUS_5,
  private val theme: String = "android:Theme.Material.NoActionBar.Fullscreen",
  private val renderingMode: RenderingMode = RenderingMode.NORMAL,
  private val appCompatEnabled: Boolean = true,
  private val renderExtensions: Set<RenderExtension> = setOf(),
  private val supportsRtl: Boolean = false,
  private val showSystemUi: Boolean = false,
  private val useDeviceResolution: Boolean = false,
  private val onNewFrame: (BufferedImage) -> Unit
) {
  private var validateAccessibility = false

  @Deprecated(
    "validateAccessibility is deprecated. " +
      "Use the AccessibilityRenderExtension for accessibility testing instead."
  )
  public constructor(
    environment: Environment = detectEnvironment(),
    deviceConfig: DeviceConfig = DeviceConfig.NEXUS_5,
    theme: String = "android:Theme.Material.NoActionBar.Fullscreen",
    renderingMode: RenderingMode = RenderingMode.NORMAL,
    appCompatEnabled: Boolean = true,
    renderExtensions: Set<RenderExtension> = setOf(),
    supportsRtl: Boolean = false,
    showSystemUi: Boolean = false,
    validateAccessibility: Boolean = false,
    useDeviceResolution: Boolean = false,
    onNewFrame: (BufferedImage) -> Unit
  ) : this(
    environment,
    deviceConfig,
    theme,
    renderingMode,
    appCompatEnabled,
    renderExtensions,
    supportsRtl,
    showSystemUi,
    useDeviceResolution,
    onNewFrame
  ) {
    this.validateAccessibility = validateAccessibility
  }

  private val logger = PaparazziLogger()
  private lateinit var sessionParams: SessionParams
  private lateinit var renderSession: RenderSessionImpl
  private lateinit var bridgeRenderSession: RenderSession

  public val layoutInflater: LayoutInflater
    get() = RenderAction.getCurrentContext().getSystemService("layout_inflater") as BridgeInflater

  public val resources: Resources
    get() = RenderAction.getCurrentContext().resources

  public val context: Context
    get() = RenderAction.getCurrentContext()

  public fun setup() {
    if (!isInitialized) {
      registerViewEditModeInterception()

      val instrumentation = ByteBuddyAgent.install()
      // Installing the patch loads android.view.View, and its interceptor can't be applied to an
      // already-loaded View.
      InterceptorRegistrar.registerMethodInterceptors()
      LayoutlibPatch.install(instrumentation)
      LayoutlibPatch.verifyApplied()
    }
  }

  public fun prepare() {
    RenderSizingState.reset()

    if (!isInitialized) {
      // Later sessions copy sessionParamsBuilder, which keeps this callback.
      val layoutlibCallback =
        PaparazziCallback(logger, environment.packageName, environment.resourcePackageNames)
      layoutlibCallback.initResources()
      renderer = Renderer(environment, layoutlibCallback, logger)
      sessionParamsBuilder = renderer.prepare()
    }
    forcePlatformSdkVersion(environment.compileSdkVersion)

    sessionParamsBuilder = sessionParamsBuilder
      .copy(
        layoutPullParser = LayoutPullParser.createFromString(contentRoot(renderingMode)),
        deviceConfig = deviceConfig,
        renderingMode = renderingMode,
        supportsRtl = supportsRtl,
        decor = showSystemUi,
        logger = logger
      )
      .withTheme(theme)

    sessionParams = sessionParamsBuilder.build()
    renderSession = createRenderSession(sessionParams)
    renderSession.init(sessionParams.timeout)
    Bitmap.setDefaultDensity(DisplayMetrics.DENSITY_DEVICE_STABLE)

    // requires LayoutInflater to be created, which is a side-effect of RenderSessionImpl.init()
    if (appCompatEnabled) {
      initializeAppCompatIfPresent()
    }

    bridgeRenderSession = createBridgeSession(renderSession, renderSession.inflate())
    // inflate() runs a real ViewRootImpl traversal, which instantiates the AnimationHandler
    // before any test code runs. Keep the "no handler outside a snapshot" invariant.
    AnimationHandler.sAnimatorHandler.set(null)
  }

  public fun teardown() {
    // The next test gets a new render session, so a frame dispatch still queued in this one would
    // never run.
    runStaleComposeFrameDispatch()
    renderSession.release()
    bridgeRenderSession.dispose()
    Looper_Accessor.cleanupThread()

    renderer.dumpDelegates()
    logger.assertNoErrors()
  }

  public fun <V : View> inflate(@LayoutRes layoutId: Int): V = layoutInflater.inflate(layoutId, null) as V

  public fun snapshot(composable: @Composable () -> Unit) {
    snapshot(composeHost(composable))
  }

  /**
   * Snapshots [composable] after its animations have run for [offsetMillis]. Every 60Hz frame up to
   * the offset is rendered, so longer offsets take proportionally longer.
   */
  public fun snapshot(offsetMillis: Long, composable: @Composable () -> Unit) {
    snapshot(composeHost(composable), offsetMillis)
  }

  private fun composeHost(composable: @Composable () -> Unit): View =
    ComposeView(context).apply {
      layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)
      setContent(composable)
    }

  @JvmOverloads
  public fun snapshot(view: View, offsetMillis: Long = 0L) {
    takeSnapshots(view, TimeUnit.MILLISECONDS.toNanos(offsetMillis), -1, 1)
  }

  @JvmOverloads
  public fun gif(view: View, start: Long = 0L, end: Long = 500L, fps: Int = 30) {
    // Add one to the frame count so we get the last frame. Otherwise a 1 second, 60 FPS animation
    // our 60th frame will be at time 983 ms, and we want our last frame to be 1,000 ms. This gets
    // us 61 frames for a 1 second animation, 121 frames for a 2 second animation, etc.
    val durationMillis = (end - start).toInt()
    val frameCount = (durationMillis * fps) / 1000 + 1
    val startNanos = TimeUnit.MILLISECONDS.toNanos(start)
    takeSnapshots(view, startNanos, fps, frameCount)
  }

  public fun unsafeUpdateConfig(
    deviceConfig: DeviceConfig? = null,
    theme: String? = null,
    renderingMode: RenderingMode? = null
  ) {
    require(deviceConfig != null || theme != null || renderingMode != null) {
      "Calling unsafeUpdateConfig requires at least one non-null argument."
    }

    logger.flushErrors()
    renderSession.release()
    bridgeRenderSession.dispose()
    Looper_Accessor.cleanupThread()

    sessionParamsBuilder = sessionParamsBuilder
      .copy(
        // Required to reset underlying parser stream
        layoutPullParser = LayoutPullParser.createFromString(contentRoot(renderingMode ?: this.renderingMode))
      )

    if (deviceConfig != null) {
      sessionParamsBuilder = sessionParamsBuilder.copy(
        deviceConfig = deviceConfig
      )
    }

    if (theme != null) {
      sessionParamsBuilder = sessionParamsBuilder.withTheme(theme)
    }

    if (renderingMode != null) {
      sessionParamsBuilder = sessionParamsBuilder.copy(renderingMode = renderingMode)
    }

    sessionParams = sessionParamsBuilder.build()
    renderSession = createRenderSession(sessionParams)
    renderSession.init(sessionParams.timeout)
    Bitmap.setDefaultDensity(DisplayMetrics.DENSITY_DEVICE_STABLE)
    bridgeRenderSession = createBridgeSession(renderSession, renderSession.inflate())
    // inflate() runs a real ViewRootImpl traversal, which instantiates the AnimationHandler
    // before any test code runs. Keep the "no handler outside a snapshot" invariant.
    AnimationHandler.sAnimatorHandler.set(null)
  }

  private fun takeSnapshots(view: View, startNanos: Long, fps: Int, frameCount: Int) {
    val viewGroup = bridgeRenderSession.rootViews[0].viewObject as ViewGroup
    val modifiedView = renderExtensions.fold(view) { currentView, renderExtension ->
      val currentSessionRenderingMode = sessionParams.renderingMode
      if (currentSessionRenderingMode == RenderingMode.SHRINK && renderExtension is AccessibilityRenderExtension) {
        throw IllegalStateException(
          "AccessibilityRenderExtension cannot be used with the SHRINK rendering mode. " +
            "See https://github.com/cashapp/paparazzi/issues/1350 for more context."
        )
      } else {
        renderExtension.renderView(currentView)
      }
    }

    System_Delegate.setNanosTime(0L)

    // Set up an UncaughtExceptionHandler to ensure that uncaught exceptions are propagated to the
    // test framework rather than being silently swallowed. See https://github.com/cashapp/paparazzi/issues/2127
    val previousUncaughtExceptionHandler = Thread.getDefaultUncaughtExceptionHandler()
    Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
      logger.error(throwable, throwable.message)
      previousUncaughtExceptionHandler?.uncaughtException(thread, throwable)
    }

    lateinit var lifecycleOwner: PaparazziLifecycleOwner

    try {
      // A frame request made after the previous snapshot is due at that snapshot's end time, which
      // this snapshot's clock may never reach.
      runStaleComposeFrameDispatch()
      // Advance the vsync by this snapshot's own frame intervals, measured from its t=0, so it moves
      // in step with the frame time Compose sees. The previous snapshot's end time is meaningless here.
      lastFrameTimeNanos = 0L
      withTime(0L, tickVsync = false) {
        // Initialize the choreographer at time=0.
      }

      // The consumer may not have compose runtime on the classpath, so we don't reference the type.
      var recomposer: Any? = null

      if (hasComposeRuntime) {
        // During onAttachedToWindow, AbstractComposeView will attempt to resolve its parent's
        // CompositionContext, which requires first finding the "content view", then using that
        // to find a root view with a ViewTreeLifecycleOwner
        viewGroup.id = android.R.id.content

        // By default, Compose UI uses its own implementation of CoroutineDispatcher, `AndroidUiDispatcher`.
        // Since this dispatcher does not provide its own implementation of Delay, it will default to using DefaultDelay which runs
        // async to our test Handler. By initializing Recomposer with Dispatchers.Main, Delay will now be backed by our test Handler,
        // synchronizing expected behavior.
        WindowRecomposerPolicy.setFactory {
          val windowRecomposer = it.createLifecycleAwareWindowRecomposer(MAIN_DISPATCHER)
          recomposer = windowRecomposer
          return@setFactory windowRecomposer
        }
      }

      if (hasLifecycleOwnerRuntime) {
        lifecycleOwner = PaparazziLifecycleOwner()
        modifiedView.setViewTreeLifecycleOwner(lifecycleOwner)

        if (hasSavedStateRegistryOwnerRuntime) {
          modifiedView.setViewTreeSavedStateRegistryOwner(PaparazziSavedStateRegistryOwner(lifecycleOwner))
        }
        if (hasAndroidxActivityRuntime) {
          modifiedView.setViewTreeOnBackPressedDispatcherOwner(PaparazziOnBackPressedDispatcherOwner(lifecycleOwner))
        }
        // Must be changed after the SavedStateRegistryOwner above has finished restoring its state.
        lifecycleOwner.registry.currentState = Lifecycle.State.RESUMED
      }

      viewGroup.addView(modifiedView)
      // Only the non-NORMAL modes derive the canvas from the content, so only those can present a
      // stale canvas to a traversal. Suppressing in NORMAL would skip a measure pass that content
      // subcomposed during measure, such as a Dialog inside a Scaffold, depends on to exist at all.
      RenderSizingState.canvasSizedForContent =
        sessionParams.renderingMode == RenderingMode.NORMAL
      if (recomposer != null) {
        // On a device, content attached during a traversal is laid out before the next frame's
        // animation callbacks run. Do the same here: enter transitions, such as AnimatedVisibility's,
        // only register their animations when the content is first measured, and onSizeChanged
        // callbacks that start animations need the size before the first frame. A transition that
        // gets a frame before then finishes at its target immediately. measure() lays out without
        // drawing, and the first frame's render then skips the layout work it would have done.
        resetExpandBaseline()
        // Lock the animation clock to the vsync as Choreographer#doFrame would, without running
        // any frame callbacks. Compose ignores a window transform cached at animation time zero.
        AnimationUtils.lockAnimationClock(TimeUnit.NANOSECONDS.toMillis(vsyncNanos))
        val result = try {
          renderSession.measure()
        } finally {
          AnimationUtils.unlockAnimationClock()
        }
        if (result.status == ERROR_UNKNOWN) {
          throw result.exception
        }
        // measure() sized the canvas for the content as it was then. Keep the first render from
        // traversing before it sizes the canvas again for anything the first frame changes.
        RenderSizingState.canvasSizedForContent =
          sessionParams.renderingMode == RenderingMode.NORMAL
      }
      if (recomposer != null && startNanos > 0L) {
        settleAtTimeZero(recomposer)
      }

      for (frame in 0 until frameCount) {
        val nowNanos = (startNanos + (frame * 1_000_000_000.0 / fps)).toLong()
        if (recomposer != null) advanceFramesTo(nowNanos)

        // If we have pendingTasks run recomposer to ensure we get the correct frame.
        var hasPendingWork = false
        withTime(nowNanos) {
          resetExpandBaseline()
          renderForResult()
          hasPendingWork = frame == 0 && recomposer.hasPendingWork()
        }

        if (hasPendingWork) {
          withTime(nowNanos) {
            resetExpandBaseline()
            renderForResult()
          }

          if (recomposer.hasPendingWork()) {
            logger.warning(
              "Pending work detected. This may cause unexpected results in your generated snapshots. ${(recomposer as Recomposer).changeCount}"
            )
          }
        }

        val image = bridgeRenderSession.readLogicalImage()
        if (validateAccessibility) {
          require(renderExtensions.isEmpty()) {
            "Running accessibility validation and render extensions simultaneously is not supported."
          }
          validateLayoutAccessibility(modifiedView, image)
        }
        onNewFrame(scaleImage(frameImage(image)))
      }
    } finally {
      if (hasLifecycleOwnerRuntime) {
        lifecycleOwner.registry.currentState = Lifecycle.State.DESTROYED
      }
      viewGroup.removeAllViews()

      // Remove any applied render extensions
      if (modifiedView !== view) {
        (view.parent as ViewGroup).removeView(view)
      }
      AnimationHandler.sAnimatorHandler.set(null)
      if (hasComposeRuntime) {
        forceReleaseComposeReferenceLeaks()
      }

      Thread.setDefaultUncaughtExceptionHandler(previousUncaughtExceptionHandler)
    }
  }

  /**
   * Since layoutlib 17.0.3 `image` is the pooled buffer backing the frame, padded to the next
   * multiple of 128 in each dimension, and `recyclableImage` is the only route to the logical
   * sub-image. It also transfers ownership of the buffer, so copy before closing.
   */
  private fun RenderSession.readLogicalImage(): BufferedImage =
    checkNotNull(recyclableImage) { "Render session produced no image" }.use { it.copy }

  /**
   * Compose animations measure play time from the first frame they receive. Rendering at t=0 until
   * the composition is idle lets effects launch and each animation receive its first frame at 0, so
   * a later offset is measured from 0 rather than from whenever the first render happened. Two
   * renders are always needed: one to compose and launch effects, one to deliver the first frame.
   */
  private fun settleAtTimeZero(recomposer: Any?) {
    for (render in 0 until MAX_SETTLE_RENDERS) {
      withTime(0L) {
        resetExpandBaseline()
        renderForResult()
      }
      if (render >= 1 && !recomposer.hasPendingWork()) return
    }
  }

  /**
   * Renders every 60Hz frame between the last frame and [targetNanos]. Handler messages (such as a
   * coroutine `delay`) and the state changes they make then run in the frame they are due, so
   * animations they start measure their play time from then rather than from [targetNanos].
   * Render-thread animations, such as ripples, only start and advance in frames that are drawn.
   *
   * The frames sit on a grid anchored at t=0, so they coincide with gif frames at 20, 30 and 60fps
   * and an offset snapshot matches the gif frame at the same time.
   */
  private fun advanceFramesTo(targetNanos: Long) {
    var frame = lastFrameTimeNanos * STEP_FPS / NANOS_PER_SECOND + 1
    var frameNanos = frame * NANOS_PER_SECOND / STEP_FPS
    while (frameNanos < targetNanos) {
      withTime(frameNanos) {
        resetExpandBaseline()
        renderForResult()
      }
      frame++
      frameNanos = frame * NANOS_PER_SECOND / STEP_FPS
    }
  }

  private fun Any?.hasPendingWork(): Boolean = hasComposeRuntime && this != null && (this as Recomposer).hasPendingWork

  private fun renderForResult() {
    val result = renderSession.render(true)
    if (result.status == ERROR_UNKNOWN) {
      throw result.exception
    }
  }

  /**
   * Runs Compose's queued frame dispatch now. AndroidUiDispatcher is process-wide and keeps a single
   * frame callback queued, holding every later frame request behind it, so if that callback never
   * runs Compose gets no more frames on this thread. Only Compose's callbacks are run: running a
   * View animator's frame early would change what it draws.
   */
  private fun runStaleComposeFrameDispatch() {
    if (!hasComposeRuntime) return
    val callbacks = RenderAction.getCurrentContext()?.sessionInteractiveData?.choreographerCallbacks ?: return
    repeat(MAX_FRAME_DISPATCH_PASSES) {
      val stale = callbacks.pendingAnimationCallbacks()
        .filter { it.action.javaClass.name.startsWith(ANDROID_UI_DISPATCHER) }
      if (stale.isEmpty()) return
      for (callback in stale) {
        callbacks.remove(Choreographer.CALLBACK_ANIMATION, callback.action, callback.token)
        (callback.action as Choreographer.FrameCallback).doFrame(TimeUnit.MILLISECONDS.toNanos(callback.dueMillis))
      }
      // Resumed frame awaiters continue through the main Handler, and may request another frame.
      executeHandlerCallbacks()
    }
  }

  private class PendingCallback(val action: Any, val token: Any?, val dueMillis: Long)

  /** Layoutlib exposes no way to list its queued callbacks, so read them from its queue directly. */
  private fun ChoreographerCallbacks.pendingAnimationCallbacks(): List<PendingCallback> {
    val byType = ChoreographerCallbacks::class.java.getDeclaredField("mCallbacksByType")
      .apply { isAccessible = true }
      .get(this) as SparseArray<*>
    val queue = byType.get(Choreographer.CALLBACK_ANIMATION) as List<*>? ?: return emptyList()
    return queue.mapNotNull { record ->
      val type = record!!.javaClass
      val action = type.getDeclaredField("mAction").apply { isAccessible = true }.get(record) ?: return@mapNotNull null
      PendingCallback(
        action = action,
        token = type.getDeclaredField("mToken").apply { isAccessible = true }.get(record),
        dueMillis = type.getDeclaredField("mDueTime").apply { isAccessible = true }.getLong(record)
      )
    }
  }

  private fun withTime(timeNanos: Long, tickVsync: Boolean = true, block: () -> Unit) {
    val frameNanos = timeNanos

    // Execute the block at the requested time.
    System_Delegate.setNanosTime(frameNanos)
    // layoutlib divides this into AnimatedVectorDrawable's native animator clock, so without a
    // per-frame value every animated vector renders at t=0 regardless of the snapshot offset.
    renderSession.setElapsedFrameTimeNanos(frameNanos)

    try {
      executeHandlerCallbacks()
      val currentTimeNanos = SystemClock_Delegate.uptimeNanos()
      /**
       * The choreographer needs to be manually ticked in order for the frame time to become visible to the native layer
       * which is necessary in order for ripples to work is compose, as well as view animation classes.
       */
      if (tickVsync) {
        // HWUI paces render-thread animations off this value, so the caller's own interval has
        // to reach it. Between snapshots the frame time restarts, so it leaves the vsync alone.
        val elapsed = currentTimeNanos - lastFrameTimeNanos
        lastFrameTimeNanos = currentTimeNanos
        if (elapsed > 0L) vsyncNanos += elapsed
      }
      Choreographer_Delegate.doFrame(vsyncNanos)

      return block()
    } catch (e: Throwable) {
      Bridge.getLog().error("broken", "Failed executing Choreographer#doFrame", e, null, null)
      throw e
    }
  }

  private fun createRenderSession(sessionParams: SessionParams): RenderSessionImpl {
    if (renderExtensions.any { it is AccessibilityRenderExtension }) {
      // Reserve space for the legend in the output image without changing the simulated display.
      sessionParams.setSizeProvider { width, height -> Dimension(width * 2, height) }
    }
    // Layoutlib offsets each session's clock by the latest time any earlier session in the process
    // reached, so uptime and wall time would depend on which tests ran first. Start every session
    // at 0 instead. HWUI's vsync comes from [vsyncNanos], which stays monotonic across sessions.
    SessionInteractiveData.sLastSessionTime.set(0L)
    val renderSession = RenderSessionImpl(sessionParams)
    renderSession.setElapsedFrameTimeNanos(0L)
    return renderSession
  }

  private fun createBridgeSession(renderSession: RenderSessionImpl, result: Result): BridgeRenderSession {
    try {
      val bridgeSessionClass = Class.forName("com.android.layoutlib.bridge.BridgeRenderSession")
      val constructor =
        bridgeSessionClass.getDeclaredConstructor(RenderSessionImpl::class.java, Result::class.java)
      constructor.isAccessible = true
      val bridgeSession = constructor.newInstance(renderSession, result) as BridgeRenderSession
      return bridgeSession
    } catch (e: Exception) {
      throw RuntimeException(e)
    }
  }

  private fun frameImage(image: BufferedImage): BufferedImage {
    // On device sized screenshot, we should apply any device specific shapes.
    if (renderingMode == RenderingMode.NORMAL && deviceConfig.screenRound == ScreenRound.ROUND) {
      val newImage = BufferedImage(image.width, image.height, image.type)
      val g = newImage.createGraphics()
      g.clip = Ellipse2D.Float(0f, 0f, image.height.toFloat(), image.width.toFloat())
      g.drawImage(image, 0, 0, image.width, image.height, null)
      return newImage
    }

    return image
  }

  private fun scaleImage(image: BufferedImage): BufferedImage {
    val scale = ImageUtils.getThumbnailScale(image)
    // Only scale images down, so we don't waste storage space enlarging smaller layouts.
    return if (scale < 1f && !useDeviceResolution) ImageUtils.scale(image, scale, scale) else image
  }

  private fun validateLayoutAccessibility(view: View, image: BufferedImage? = null) {
    LayoutValidator.updatePolicy(
      Policy(
        EnumSet.of(Type.ACCESSIBILITY, Type.RENDER, Type.INTERNAL_ERROR),
        EnumSet.of(Level.ERROR, Level.WARNING)
      )
    )

    val validationResults = LayoutValidator.validate(view, image, 1f, 1f)
    validationResults.issues.forEach { issue ->
      val issueViewId = validationResults.srcMap[issue.mSrcId]?.id ?: NO_ID
      val issueViewName = if (issueViewId != NO_ID) {
        view.resources.getResourceName(issueViewId)
      } else {
        "no-id"
      }

      logger.warning(
        format = "\u001B[33mAccessibility issue of type {0} on {1}:\u001B[0m {2} \nSee: {3}",
        issue.mCategory,
        issueViewName,
        issue.mMsg,
        issue.mHelpfulUrl
      )
    }
  }

  private fun forcePlatformSdkVersion(compileSdkVersion: Int) {
    val buildVersionClass = try {
      PaparazziSdk::class.java.classLoader.loadClass("android.os.Build\$VERSION")
    } catch (e: ClassNotFoundException) {
      // Project unit tests don't load Android platform code
      return
    }
    buildVersionClass
      .getFieldReflectively("SDK_INT")
      .setStaticValue(compileSdkVersion)
  }

  private fun initializeAppCompatIfPresent() {
    lateinit var appCompatDelegateClass: Class<*>
    try {
      // See androidx.appcompat.widget.AppCompatDrawableManager#preload()
      val appCompatDrawableManagerClass =
        Class.forName("androidx.appcompat.widget.AppCompatDrawableManager")
      val preloadMethod = appCompatDrawableManagerClass.getMethod("preload")
      preloadMethod.invoke(null)

      appCompatDelegateClass = Class.forName("androidx.appcompat.app.AppCompatDelegate")
    } catch (e: ClassNotFoundException) {
      logger.verbose("AppCompat not found on classpath")
      return
    }

    // See androidx.appcompat.app.AppCompatDelegateImpl#installViewFactory()
    if (layoutInflater.factory == null) {
      layoutInflater.factory2 = object : LayoutInflater.Factory2 {
        override fun onCreateView(parent: View?, name: String, context: Context, attrs: AttributeSet): View? {
          val appCompatViewInflaterClass =
            Class.forName("androidx.appcompat.app.AppCompatViewInflater")

          val createViewMethod = appCompatViewInflaterClass
            .getDeclaredMethod(
              "createView",
              View::class.java,
              String::class.java,
              Context::class.java,
              AttributeSet::class.java,
              Boolean::class.javaPrimitiveType,
              Boolean::class.javaPrimitiveType,
              Boolean::class.javaPrimitiveType,
              Boolean::class.javaPrimitiveType
            )
            .apply { isAccessible = true }

          val inheritContext = true
          val readAndroidTheme = true
          val readAppTheme = true
          val wrapContext = true

          val newAppCompatViewInflaterInstance = appCompatViewInflaterClass
            .getConstructor()
            .newInstance()

          return createViewMethod.invoke(
            newAppCompatViewInflaterInstance, parent, name, context, attrs,
            inheritContext, readAndroidTheme, readAppTheme, wrapContext
          ) as View?
        }

        override fun onCreateView(name: String, context: Context, attrs: AttributeSet): View? =
          onCreateView(null, name, context, attrs)
      }
    } else {
      if (!appCompatDelegateClass.isAssignableFrom(layoutInflater.factory2::class.java)) {
        throw IllegalStateException(
          "The LayoutInflater already has a Factory installed so we can not install AppCompat's"
        )
      }
    }
  }

  private fun registerViewEditModeInterception() {
    InterceptorRegistrar.addMethodInterceptor(
      "android.view.View",
      "isInEditMode",
      EditModeInterceptor::class.java
    )
  }

  private fun forceReleaseComposeReferenceLeaks() {
    // AndroidUiDispatcher is backed by a Handler, by executing one last time
    // we give the dispatcher the ability to clean-up / release its callbacks.
    executeHandlerCallbacks()
  }

  /**
   * An expanding axis grows the canvas by the difference between the content's natural size and its
   * measured size, added to the size the canvas already had. That is only correct once. layoutlib
   * keeps the measured size across renders and Paparazzi renders repeatedly, so the difference is
   * added again on top of an already-expanded canvas and it outgrows the content. Clearing the
   * measured size gives every render the same device-sized starting point.
   */
  private fun resetExpandBaseline() {
    val renderingMode = sessionParams.renderingMode
    if (renderingMode.horizAction == SizeAction.EXPAND ||
      renderingMode.vertAction == SizeAction.EXPAND
    ) {
      renderSession.invalidateRenderingSize()
    }
  }

  private fun executeHandlerCallbacks() {
    // Avoid ConcurrentModificationException in
    // RenderAction.currentContext.sessionInteractiveData.handlerMessageQueue.runnablesMap which is a WeakHashMap
    // https://android.googlesource.com/platform/tools/adt/idea/+/c331c9b2f4334748c55c29adec3ad1cd67e45df2/designer/src/com/android/tools/idea/uibuilder/scene/LayoutlibSceneManager.java#1558
    synchronized(this) {
      // https://android.googlesource.com/platform/frameworks/layoutlib/+/ebdd83e4be7e8d89a38e3f316b2e15112f61ca30%5E%21/#F1
      val uptimeNanos = SystemClock_Delegate.uptimeNanos()

      // https://android.googlesource.com/platform/frameworks/layoutlib/+/d58aa4703369e109b24419548f38b422d5a44738/bridge/src/com/android/layoutlib/bridge/BridgeRenderSession.java#171
      // BridgeRenderSession.executeCallbacks aggressively tears down the main Looper and BridgeContext, so we call the static delegates ourselves.
      Handler_Delegate.executeCallbacks(uptimeNanos)
    }
  }

  internal companion object {
    /**
     * The vsync handed to `Choreographer#doFrame`. It advances by the caller's own frame interval and
     * never goes backward.
     *
     * Process-wide because HWUI's render thread is: its TimeLord ignores any vsync that isn't later
     * than the last one it accepted, from any session, so a per-[PaparazziSdk] counter would freeze
     * render-thread animations after an earlier test advanced it.
     *
     * AndroidComposeView resets its window transform cache timestamp to zero during layout.
     * At animation time zero it would reuse the initial Offset.Infinite for positionOnScreen().
     * Layoutlib avoids this with a session offset (2cb8f1ab70). We reset that offset, so
     * start vsync at the first nonzero millisecond without advancing simulated uptime.
     */
    private var vsyncNanos = TimeUnit.MILLISECONDS.toNanos(1L)

    private var lastFrameTimeNanos = 0L

    private const val MAX_SETTLE_RENDERS = 5
    private const val MAX_FRAME_DISPATCH_PASSES = 5

    /** The rate frames are rendered at between the times a snapshot or gif captures. */
    private const val STEP_FPS = 60L
    private const val NANOS_PER_SECOND = 1_000_000_000L

    private const val ANDROID_UI_DISPATCHER = "androidx.compose.ui.platform.AndroidUiDispatcher"

    internal lateinit var renderer: Renderer
    internal val isInitialized get() = ::renderer.isInitialized

    internal lateinit var sessionParamsBuilder: SessionParamsBuilder

    private val MAIN_DISPATCHER by lazy {
      Handler.getMain().asCoroutineDispatcher("Paparazzi-Main")
    }

    private val hasComposeRuntime: Boolean = isPresentInClasspath(
      "androidx.compose.runtime.snapshots.SnapshotKt",
      "androidx.compose.ui.platform.AndroidUiDispatcher"
    )
    private val hasLifecycleOwnerRuntime = isPresentInClasspath(
      "androidx.lifecycle.ViewTreeLifecycleOwner"
    )
    private val hasSavedStateRegistryOwnerRuntime = isPresentInClasspath(
      "androidx.savedstate.SavedStateRegistryController\$Companion"
    )
    private val hasAndroidxActivityRuntime = isPresentInClasspath(
      "androidx.activity.ViewTreeOnBackPressedDispatcherOwner"
    )

    private fun contentRoot(renderingMode: RenderingMode) =
      """
        |<?xml version="1.0" encoding="utf-8"?>
        |<${if (hasComposeRuntime) "app.cash.paparazzi.internal.ComposeViewAdapter" else "FrameLayout"}
        |     xmlns:android="http://schemas.android.com/apk/res/android"
        |              android:layout_width="${if (renderingMode.horizAction == RenderingMode.SizeAction.SHRINK) "wrap_content" else "match_parent"}"
        |              android:layout_height="${if (renderingMode.vertAction == RenderingMode.SizeAction.SHRINK) "wrap_content" else "match_parent"}"/>
      """.trimMargin()

    private fun isPresentInClasspath(vararg classNames: String): Boolean {
      return try {
        for (className in classNames) {
          Class.forName(className)
        }
        true
      } catch (e: ClassNotFoundException) {
        false
      }
    }
  }
}
