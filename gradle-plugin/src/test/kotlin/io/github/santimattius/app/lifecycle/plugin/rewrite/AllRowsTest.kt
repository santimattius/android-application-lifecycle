package io.github.santimattius.app.lifecycle.plugin.rewrite

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import androidx.fragment.app.Fragment
import fixtures.Recorder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.objectweb.asm.ClassWriter
import org.objectweb.asm.Opcodes
import org.objectweb.asm.Type

/**
 * Generates one static method per table row (and per receiver flavour: the row's own class and a
 * subtype) that performs the original call, rewrites the class and checks every hook fires once.
 */
class AllRowsTest {

    private val className = "gen/AllRows"
    private val table = HookTable.default()

    @Before
    fun clear() = Recorder.events.clear()

    private fun subtypeOwner(rule: HookRule) = when (rule.receiverOwner) {
        "android/content/Context" -> "android/app/Activity"
        "android/app/Activity" -> "fixtures/ActivityCaller"
        "android/app/Fragment" -> "fixtures/FrameworkFragmentCaller"
        "android/app/PendingIntent" -> "android/app/PendingIntent" // final: no subtype exists
        else -> "fixtures/FragmentCaller"
    }

    private fun generate(): ByteArray {
        val cw = ClassWriter(ClassWriter.COMPUTE_MAXS)
        cw.visit(Opcodes.V17, Opcodes.ACC_PUBLIC or Opcodes.ACC_SUPER, className, null, "java/lang/Object", null)
        table.rules.forEachIndexed { n, rule ->
            for ((prefix, owner) in listOf("r" to rule.receiverOwner, "s" to subtypeOwner(rule))) {
                val args = Type.getArgumentTypes(rule.descriptor)
                val ret = Type.getReturnType(rule.descriptor)
                val desc = Type.getMethodDescriptor(ret, Type.getObjectType(owner), *args)
                val mv = cw.visitMethod(Opcodes.ACC_PUBLIC or Opcodes.ACC_STATIC, "$prefix$n", desc, null, null)
                mv.visitCode()
                var slot = 0
                for (t in listOf(Type.getObjectType(owner)) + args) {
                    mv.visitVarInsn(t.getOpcode(Opcodes.ILOAD), slot)
                    slot += t.size
                }
                mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, owner, rule.method, rule.descriptor, false)
                mv.visitInsn(ret.getOpcode(Opcodes.IRETURN))
                mv.visitMaxs(0, 0)
                mv.visitEnd()
            }
        }
        cw.visitEnd()
        return cw.toByteArray()
    }

    private fun argument(t: Type): Any? = when (t.descriptor) {
        "I" -> 0
        "Landroid/content/Intent;" -> Intent().also { it.result = true }
        "[Landroid/content/Intent;" -> arrayOf(Intent())
        "Landroid/content/IntentSender;" -> IntentSender()
        "Landroid/app/Activity;" -> Activity()
        "Landroid/app/Fragment;" -> android.app.Fragment()
        "Landroid/content/Context;" -> Context()
        else -> null
    }

    private fun receiver(owner: String): Any = when (owner) {
        "android/content/Context" -> Context()
        "android/app/Activity" -> Activity()
        "androidx/fragment/app/Fragment" -> Fragment()
        "android/app/Fragment" -> android.app.Fragment()
        "android/app/PendingIntent" -> android.app.PendingIntent()
        "fixtures/FrameworkFragmentCaller" -> fixtures.FrameworkFragmentCaller()
        "fixtures/ActivityCaller" -> fixtures.ActivityCaller()
        else -> fixtures.FragmentCaller()
    }

    @Test
    fun everyTableRowIsRewrittenAndLinksAgainstItsHook() {
        val original = generate()
        val rewritten = rewrite(original)
        val loader = FixtureLoader(mapOf("gen.AllRows" to rewritten))
        assertEquals("", staticVerify(rewritten, loader))
        val clazz = loader.loadClass("gen.AllRows")
        val before = maxStacks(original)
        val after = maxStacks(rewritten)

        table.rules.forEachIndexed { n, rule ->
            for ((prefix, owner) in listOf("r" to rule.receiverOwner, "s" to subtypeOwner(rule))) {
                Recorder.events.clear()
                val args = Type.getArgumentTypes(rule.descriptor).map(::argument)
                val method = clazz.methods.first { it.name == "$prefix$n" }
                val result = method.invoke(null, receiver(owner), *args.toTypedArray())
                val ret = Type.getReturnType(rule.descriptor)
                if (ret.sort == Type.BOOLEAN) assertEquals(true, result)
                val hookLabel = "${rule.hookMethod}/${Type.getArgumentTypes(rule.hookDescriptor).size}"
                val origLabel = "${rule.method}/${Type.getArgumentTypes(rule.descriptor).size}"
                assertEquals(
                    "$prefix$n ${rule.method}${rule.descriptor}",
                    listOf("hook:$hookLabel@gen.AllRows#$prefix$n", "orig:$origLabel"),
                    Recorder.events.toList(),
                )
                val key = method.name + Type.getMethodDescriptor(method)
                assertEquals(key, before.getValue(key) + 2, after.getValue(key))
            }
        }
        assertTrue(table.rules.size == 38)
    }
}
