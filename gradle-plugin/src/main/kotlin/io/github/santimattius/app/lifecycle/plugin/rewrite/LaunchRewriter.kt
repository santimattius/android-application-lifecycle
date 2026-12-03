package io.github.santimattius.app.lifecycle.plugin.rewrite

import org.objectweb.asm.ClassVisitor
import org.objectweb.asm.MethodVisitor
import org.objectweb.asm.Opcodes

/**
 * Answers subtype questions about JVM internal names; null when the answer cannot be determined.
 * Implementations must be thread-safe: AGP creates class visitors concurrently.
 */
fun interface HierarchyResolver {
    fun isSubtypeOf(owner: String, ancestor: String): Boolean?
}

/** A matching call whose receiver type could not be classified, so it was left as is. */
data class UnresolvedCall(
    val callerClass: String,
    val callerMethod: String,
    val owner: String,
    val name: String,
    val descriptor: String,
)

/** Receives rewrite diagnostics. Implementations must be thread-safe, see [HierarchyResolver]. */
fun interface RewriteDiagnostics {
    fun unresolvedReceiver(call: UnresolvedCall)
}

/**
 * Redirects `startActivity`-style call sites to the `:core` launch hooks.
 *
 * A call is rewritten only if it is an `INVOKEVIRTUAL` (the table has no interface receivers, so
 * `INVOKEINTERFACE` never matches), its name and descriptor are in the [table], and its static
 * owner is the rule's receiver class or a subtype of it. `INVOKESPECIAL` (super calls, which must
 * not re-enter the hook) and `INVOKESTATIC` are never touched. When [resolver] cannot classify the
 * owner the call is left alone and reported through [diagnostics].
 *
 * The stack at the call is `[receiver, args...]`. The rewrite pushes the caller's binary class name
 * and method name (`LDC`, `LDC`) and emits `INVOKESTATIC` of the hook, whose descriptor is the
 * original with the receiver prepended and two Strings appended and which returns the same type.
 * The stack after the call equals that of the original, so branch frames stay valid and stack map
 * frames need no recomputation (use `COPY_FRAMES`/`EXPAND_FRAMES`, not `COMPUTE_FRAMES`). Only the
 * two Strings raise the peak, hence `maxStack` grows by 2 in every method with a rewrite; other
 * methods are untouched. With `COMPUTE_MAXS` the writer recomputes it anyway.
 *
 * Known limits: method references and other `invokedynamic` call sites, reflection and
 * `PendingIntent.send` are not rewritten. The baked class and method names are those of the
 * bytecode seen here, before any R8 renaming.
 *
 * A method whose code is within a few hundred bytes of the 64KB limit can overflow after
 * rewriting; the writer then throws `MethodTooLargeException`, which AGP reports as an
 * instrumentation failure of that class. The mitigation is the excludes DSL planned in the plugin
 * slice. A null receiver now throws its `NullPointerException` inside the hook instead of at the
 * original call site.
 *
 * The instance holds per class state; create one per class. [resolver] and [diagnostics] are shared
 * across concurrently created visitors and must be thread-safe. The `ClassVisitor` API cannot tell
 * up front whether a class has a matching call, so a method wrapper is created for every method
 * that has code; abstract and native methods are passed through unwrapped.
 */
class LaunchRewriter(
    next: ClassVisitor?,
    private val table: HookTable,
    private val resolver: HierarchyResolver,
    private val diagnostics: RewriteDiagnostics,
) : ClassVisitor(Opcodes.ASM9, next) {

    private var internalName = ""

    override fun visit(
        version: Int,
        access: Int,
        name: String,
        signature: String?,
        superName: String?,
        interfaces: Array<out String>?,
    ) {
        internalName = name
        super.visit(version, access, name, signature, superName, interfaces)
    }

    override fun visitMethod(
        access: Int,
        name: String,
        descriptor: String,
        signature: String?,
        exceptions: Array<out String>?,
    ): MethodVisitor? {
        val delegate = super.visitMethod(access, name, descriptor, signature, exceptions) ?: return null
        if (access and (Opcodes.ACC_ABSTRACT or Opcodes.ACC_NATIVE) != 0) return delegate
        return CallSiteRewriter(delegate, internalName.replace('/', '.'), name)
    }

    private inner class CallSiteRewriter(
        delegate: MethodVisitor,
        private val callerClass: String,
        private val callerMethod: String,
    ) : MethodVisitor(Opcodes.ASM9, delegate) {

        private var rewrote = false

        override fun visitMethodInsn(opcode: Int, owner: String, name: String, descriptor: String, isInterface: Boolean) {
            val rule = if (opcode == Opcodes.INVOKEVIRTUAL) ruleFor(owner, name, descriptor) else null
            if (rule == null) {
                super.visitMethodInsn(opcode, owner, name, descriptor, isInterface)
                return
            }
            rewrote = true
            super.visitLdcInsn(callerClass)
            super.visitLdcInsn(callerMethod)
            super.visitMethodInsn(Opcodes.INVOKESTATIC, rule.hookOwner, rule.hookMethod, rule.hookDescriptor, false)
        }

        override fun visitMaxs(maxStack: Int, maxLocals: Int) {
            super.visitMaxs(if (rewrote) maxStack + 2 else maxStack, maxLocals)
        }

        private fun ruleFor(owner: String, name: String, descriptor: String): HookRule? {
            val candidates = table.candidates(name, descriptor)
            if (candidates.isEmpty() || owner.startsWith("[")) return null
            var unknown = false
            for (rule in candidates) {
                when (resolver.isSubtypeOf(owner, rule.receiverOwner)) {
                    true -> return rule
                    null -> unknown = true
                    false -> Unit
                }
            }
            if (unknown) diagnostics.unresolvedReceiver(UnresolvedCall(callerClass, callerMethod, owner, name, descriptor))
            return null
        }
    }
}
