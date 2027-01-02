package app.cash.paparazzi.internal.layoutlib

import org.objectweb.asm.ClassReader
import org.objectweb.asm.ClassVisitor
import org.objectweb.asm.ClassWriter
import org.objectweb.asm.FieldVisitor
import org.objectweb.asm.Label
import org.objectweb.asm.MethodVisitor
import org.objectweb.asm.Opcodes
import org.objectweb.asm.Type
import java.lang.instrument.ClassFileTransformer
import java.lang.instrument.Instrumentation
import java.security.ProtectionDomain

/**
 * ASM patches for layoutlib's edit-mode, canvas-sizing and window-inset paths.
 *
 * 1. `View.isInEditMode()` always returns false.
 * 2. A traversal can run before the canvas has been sized for the content
 *    ([RenderSizingState.canvasSizedForContent]).
 * 3. The canvas is sized from the base window alone, and windows are then positioned inside the
 *    device display rather than inside that canvas ([WindowSizingSupport.finishMeasureLayout],
 *    [WindowSizingSupport.finishRelayout]).
 * 4. The renderer caches window positions across relayouts
 *    ([WindowSizingSupport.refreshWindowComposition]).
 * 5. The base window loses its seeded insets on relayout, and its outer decor can inset content
 *    that Layoutlib already positions ([WindowInsetsSupport]).
 *
 * Every target is loaded up front and patched by retransformation, so the patch applies the same
 * way whether or not another test in this JVM already loaded it.
 *
 * Existing stack map frames are retained. The traversal guard adds one explicit frame with the
 * method's original entry locals; every other hook is straight-line code with no new locals, and
 * anything conditional lives in the support code it calls. Computing frames here would load
 * Android classes from inside a class-loading callback.
 */
internal object LayoutlibPatch {
  private enum class Patch { EDIT_MODE, SET_CONTENT_VIEW, TRAVERSAL, MEASURE_LAYOUT, RELAYOUT, DRAW }

  private class Target(
    val binaryName: String,
    val methodName: String,
    val descriptor: String,
    val patch: Patch
  ) {
    val internalName = binaryName.replace('.', '/')

    @Volatile var status = "not transformed"
  }

  private const val APPLIED = "applied"
  private const val STATE = "app/cash/paparazzi/internal/layoutlib/RenderSizingState"
  private const val SIZING = "app/cash/paparazzi/internal/layoutlib/WindowSizingSupport"
  private const val INSETS = "app/cash/paparazzi/internal/layoutlib/WindowInsetsSupport"
  private val targets = listOf(
    Target("android.view.View", "isInEditMode", "()Z", Patch.EDIT_MODE),
    Target(
      "com.android.internal.policy.PhoneWindow",
      "setContentView",
      "(Landroid/view/View;)V",
      Patch.SET_CONTENT_VIEW
    ),
    Target("android.view.ViewRootImpl", "performTraversals", "(J)V", Patch.TRAVERSAL),
    Target(
      "com.android.layoutlib.bridge.impl.RenderSessionImpl",
      "measureLayout",
      "(Lcom/android/ide/common/rendering/api/SessionParams;)V",
      Patch.MEASURE_LAYOUT
    ),
    Target(
      "com.android.layoutlib.bridge.impl.BridgeWindowSession",
      "relayout",
      "(Landroid/view/IWindow;Landroid/view/WindowManager\$LayoutParams;IIIIII" +
        "Landroid/view/WindowRelayoutResult;Landroid/view/SurfaceControl;)I",
      Patch.RELAYOUT
    ),
    Target("android.view.LayoutlibRenderer", "draw", "(Ljava/util/List;)V", Patch.DRAW)
  )

  // Keep these in argument order for WindowSizingSupport.finishMeasureLayout.
  private val measureFields = mapOf(
    "mViewRoot" to "Landroid/view/ViewGroup;",
    "mMeasuredScreenWidth" to "I",
    "mMeasuredScreenHeight" to "I",
    "mNewRenderSize" to "Z"
  )
  private var installed = false

  @Synchronized
  fun install(instrumentation: Instrumentation) {
    if (installed) return
    val loader = LayoutlibPatch::class.java.classLoader
    val classes = targets.mapNotNull { target ->
      try {
        Class.forName(target.binaryName, false, loader)
      } catch (e: ClassNotFoundException) {
        target.status = "class not found"
        null
      }
    }
    val transformer = Transformer(loader)
    instrumentation.addTransformer(transformer, true)
    try {
      instrumentation.retransformClasses(*classes.toTypedArray())
      installed = true
    } catch (t: Throwable) {
      instrumentation.removeTransformer(transformer)
      throw t
    }
  }

  /** The JVM swallows transformer exceptions, so explicitly verify the target shapes. */
  fun verifyApplied() {
    val broken = targets.filter { it.status != APPLIED }
    check(broken.isEmpty()) {
      buildString {
        append("Paparazzi could not patch layoutlib's rendering path. ")
        append("This layoutlib is not the shape Paparazzi was built against. ")
        append("RenderingMode.V_SCROLL/H_SCROLL/FULL_EXPAND would silently produce an unexpanded ")
        append("canvas, and RenderingMode.SHRINK would size the canvas from the base window ")
        append("alone - rendering a dialog-only layout at 0x0. ")
        append("System-UI snapshots could also lose their safe drawing insets or apply them twice. ")
        append("Unpatched targets:")
        broken.forEach { append("\n  - ${it.binaryName}#${it.methodName}${it.descriptor}: ${it.status}") }
      }
    }
  }

  private class Transformer(private val targetLoader: ClassLoader) : ClassFileTransformer {
    override fun transform(
      loader: ClassLoader?,
      className: String?,
      classBeingRedefined: Class<*>?,
      protectionDomain: ProtectionDomain?,
      classfileBuffer: ByteArray
    ): ByteArray? {
      if (loader !== targetLoader) return null
      val target = targets.firstOrNull { it.internalName == className } ?: return null
      return try {
        val reader = ClassReader(classfileBuffer)
        val writer = ClassWriter(reader, 0)
        val overloads = mutableListOf<String>()
        val fields = mutableMapOf<String, String>()
        var matches = 0
        reader.accept(
          object : ClassVisitor(Opcodes.ASM9, writer) {
            override fun visitField(
              access: Int,
              name: String,
              descriptor: String,
              signature: String?,
              value: Any?
            ): FieldVisitor? {
              fields[name] = descriptor
              return super.visitField(access, name, descriptor, signature, value)
            }

            override fun visitMethod(
              access: Int,
              name: String,
              descriptor: String,
              signature: String?,
              exceptions: Array<String>?
            ): MethodVisitor {
              val delegate = super.visitMethod(access, name, descriptor, signature, exceptions)
              if (name != target.methodName) return delegate
              overloads += descriptor
              if (descriptor != target.descriptor || access and Opcodes.ACC_STATIC != 0) return delegate
              matches++
              return when (target.patch) {
                Patch.EDIT_MODE -> editModeVisitor(delegate)
                Patch.SET_CONTENT_VIEW -> entryHook(
                  delegate,
                  INSETS,
                  "configureBaseWindow",
                  "(Landroid/view/Window;Landroid/view/View;)V"
                )
                Patch.TRAVERSAL -> traversalVisitor(delegate, target.internalName, descriptor)
                Patch.MEASURE_LAYOUT -> measureLayoutVisitor(delegate, target.internalName)
                Patch.RELAYOUT -> relayoutVisitor(delegate)
                Patch.DRAW -> entryHook(
                  delegate,
                  SIZING,
                  "refreshWindowComposition",
                  "(Ljava/lang/Object;Ljava/util/List;)V"
                )
              }
            }
          },
          ClassReader.EXPAND_FRAMES
        )
        when {
          matches != 1 -> {
            target.status = "expected one instance method with descriptor ${target.descriptor}; " +
              "found $matches; declared overloads: ${overloads.joinToString().ifEmpty { "<none>" }}"
            null
          }
          target.patch == Patch.MEASURE_LAYOUT && measureFields.any { (name, type) -> fields[name] != type } -> {
            target.status = "unexpected measureLayout fields: $fields"
            null
          }
          else -> writer.toByteArray().also { target.status = APPLIED }
        }
      } catch (t: Throwable) {
        target.status = "transform threw ${t::class.java.name}: ${t.message}"
        null
      }
    }
  }

  private fun editModeVisitor(delegate: MethodVisitor) =
    object : MethodVisitor(Opcodes.ASM9, delegate) {
      override fun visitCode() {
        super.visitCode()
        super.visitInsn(Opcodes.ICONST_0)
        super.visitInsn(Opcodes.IRETURN)
        super.visitMaxs(1, 1)
        super.visitEnd()
        // Keep method annotations, but discard the original code, handlers, frames and debug data.
        mv = null
      }
    }

  /** Calls a static `hook(this, arg0)` on entry. */
  private fun entryHook(delegate: MethodVisitor, owner: String, name: String, descriptor: String) =
    object : MethodVisitor(Opcodes.ASM9, delegate) {
      override fun visitCode() {
        super.visitCode()
        super.visitVarInsn(Opcodes.ALOAD, 0)
        super.visitVarInsn(Opcodes.ALOAD, 1)
        super.visitMethodInsn(Opcodes.INVOKESTATIC, owner, name, descriptor, false)
      }

      override fun visitMaxs(maxStack: Int, maxLocals: Int) {
        super.visitMaxs(maxOf(maxStack, 2), maxLocals)
      }
    }

  private fun traversalVisitor(delegate: MethodVisitor, owner: String, descriptor: String) =
    object : MethodVisitor(Opcodes.ASM9, delegate) {
      override fun visitCode() {
        super.visitCode()
        // Avoid a premature traversal before measureLayout establishes the content-sized canvas.
        val proceed = Label()
        super.visitFieldInsn(Opcodes.GETSTATIC, STATE, "canvasSizedForContent", "Z")
        super.visitJumpInsn(Opcodes.IFNE, proceed)
        super.visitInsn(Opcodes.RETURN)
        super.visitLabel(proceed)
        val locals = entryFrameLocals(owner, descriptor)
        super.visitFrame(Opcodes.F_NEW, locals.size, locals, 0, emptyArray())
      }

      override fun visitMaxs(maxStack: Int, maxLocals: Int) {
        super.visitMaxs(maxOf(maxStack, 1), maxLocals)
      }
    }

  private fun measureLayoutVisitor(delegate: MethodVisitor, owner: String) =
    object : MethodVisitor(Opcodes.ASM9, delegate) {
      override fun visitInsn(opcode: Int) {
        if (opcode == Opcodes.RETURN) {
          super.visitVarInsn(Opcodes.ALOAD, 0) // receiver for mNewRenderSize
          super.visitVarInsn(Opcodes.ALOAD, 1) // SessionParams
          for ((name, type) in measureFields) {
            super.visitVarInsn(Opcodes.ALOAD, 0)
            super.visitFieldInsn(Opcodes.GETFIELD, owner, name, type)
          }
          super.visitMethodInsn(
            Opcodes.INVOKESTATIC, SIZING, "finishMeasureLayout",
            "(Lcom/android/ide/common/rendering/api/SessionParams;Landroid/view/ViewGroup;IIZ)Z", false
          )
          super.visitFieldInsn(Opcodes.PUTFIELD, owner, "mNewRenderSize", "Z")
          for ((field, state) in listOf(
            "mMeasuredScreenWidth" to "canvasWidth",
            "mMeasuredScreenHeight" to "canvasHeight"
          )) {
            super.visitVarInsn(Opcodes.ALOAD, 0)
            super.visitFieldInsn(Opcodes.GETSTATIC, STATE, state, "I")
            super.visitFieldInsn(Opcodes.PUTFIELD, owner, field, "I")
          }
        }
        super.visitInsn(opcode)
      }

      override fun visitMaxs(maxStack: Int, maxLocals: Int) {
        super.visitMaxs(maxOf(maxStack, 6), maxLocals)
      }
    }

  private fun relayoutVisitor(delegate: MethodVisitor) =
    object : MethodVisitor(Opcodes.ASM9, delegate) {
      override fun visitCode() {
        super.visitCode()
        super.visitVarInsn(Opcodes.ALOAD, 1) // IWindow
        super.visitVarInsn(Opcodes.ALOAD, 9) // WindowRelayoutResult
        super.visitMethodInsn(
          Opcodes.INVOKESTATIC, INSETS, "beforeRelayout",
          "(Landroid/view/IWindow;Landroid/view/WindowRelayoutResult;)V", false
        )
      }

      override fun visitInsn(opcode: Int) {
        if (opcode == Opcodes.IRETURN) {
          // Leave the original integer result below the hook's arguments on the operand stack.
          super.visitVarInsn(Opcodes.ALOAD, 1)
          super.visitVarInsn(Opcodes.ALOAD, 2)
          super.visitVarInsn(Opcodes.ILOAD, 3)
          super.visitVarInsn(Opcodes.ILOAD, 4)
          super.visitVarInsn(Opcodes.ALOAD, 9)
          super.visitMethodInsn(
            Opcodes.INVOKESTATIC, SIZING, "finishRelayout",
            "(Landroid/view/IWindow;Landroid/view/WindowManager\$LayoutParams;II" +
              "Landroid/view/WindowRelayoutResult;)V",
            false
          )
        }
        super.visitInsn(opcode)
      }

      override fun visitMaxs(maxStack: Int, maxLocals: Int) {
        super.visitMaxs(maxOf(maxStack, 6), maxLocals)
      }
    }

  /** The verifier's locals on entry to an instance method, in ASM's expanded frame format. */
  private fun entryFrameLocals(owner: String, descriptor: String): Array<Any> =
    (
      listOf<Any>(owner) + Type.getArgumentTypes(descriptor).map { type ->
        when (type.sort) {
          Type.BOOLEAN, Type.BYTE, Type.CHAR, Type.SHORT, Type.INT -> Opcodes.INTEGER
          Type.FLOAT -> Opcodes.FLOAT
          Type.LONG -> Opcodes.LONG
          Type.DOUBLE -> Opcodes.DOUBLE
          else -> type.internalName
        }
      }
      ).toTypedArray()
}
