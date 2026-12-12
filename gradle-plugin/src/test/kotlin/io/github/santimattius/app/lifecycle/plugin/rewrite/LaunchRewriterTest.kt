package io.github.santimattius.app.lifecycle.plugin.rewrite

import android.content.Intent
import fixtures.Recorder
import java.lang.reflect.InvocationTargetException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class LaunchRewriterTest {

    private class Env(val loader: ClassLoader, val reports: List<UnresolvedCall>, val bytes: Map<String, ByteArray>) {
        fun create(name: String, vararg args: Any): Any {
            val c = loader.loadClass(name)
            val ctor = c.constructors.first { it.parameterCount == args.size }
            return ctor.newInstance(*args)
        }

        fun call(target: Any, method: String, vararg args: Any?): Any? {
            val m = target.javaClass.methods.first { it.name == method && it.parameterCount == args.size }
            return try {
                m.invoke(target, *args)
            } catch (e: InvocationTargetException) {
                throw e.targetException
            }
        }
    }

    private fun env(
        vararg names: String,
        resolver: HierarchyResolver = ClasspathResolver(),
        rewriteThem: Boolean = true,
    ): Env {
        val reports = mutableListOf<UnresolvedCall>()
        val bytes = names.associateWith { name ->
            val raw = classBytes(name.replace('.', '/'))!!
            if (rewriteThem) rewrite(raw, resolver, { reports += it }) else raw
        }
        return Env(FixtureLoader(bytes), reports, bytes)
    }

    @Before
    fun clear() {
        Recorder.events.clear()
    }

    private fun intent(fail: Boolean = false, result: Boolean = false) =
        Intent().also { it.fail = fail; it.result = result }

    private val events get() = Recorder.events.toList()

    @Test
    fun contextHookThroughAnActivitySubclassOwner() {
        val e = env("fixtures.ActivityCaller")
        e.call(e.create("fixtures.ActivityCaller"), "go", intent())
        assertEquals(
            listOf("hook:startActivity/4@fixtures.ActivityCaller#go", "orig:startActivity/1"),
            events,
        )
    }

    @Test
    fun optionsOverloadAndActivityHook() {
        val e = env("fixtures.ActivityCaller")
        val target = e.create("fixtures.ActivityCaller")
        e.call(target, "goWithOptions", intent(), null)
        e.call(target, "forResult", intent(), 7)
        assertEquals(
            listOf(
                "hook:startActivity/5@fixtures.ActivityCaller#goWithOptions", "orig:startActivity/2",
                "hook:startActivityForResult/5@fixtures.ActivityCaller#forResult", "orig:startActivityForResult/2",
            ),
            events,
        )
    }

    @Test
    fun booleanResultFeedsTheBranchUnchanged() {
        val e = env("fixtures.ActivityCaller")
        val target = e.create("fixtures.ActivityCaller")
        assertEquals(true, e.call(target, "ifNeeded", intent(result = true), 1))
        assertEquals(false, e.call(target, "ifNeeded", intent(result = false), 1))
        assertEquals(2, events.count { it.startsWith("hook:startActivityIfNeeded/5@fixtures.ActivityCaller#ifNeeded") })
        assertEquals(2, events.count { it == "orig:startActivityIfNeeded/2" })
    }

    @Test
    fun exceptionsPropagateAndTheOriginalRunsOnce() {
        val e = env("fixtures.ActivityCaller")
        try {
            e.call(e.create("fixtures.ActivityCaller"), "go", intent(fail = true))
            fail("expected IllegalStateException")
        } catch (ex: IllegalStateException) {
            assertEquals("boom", ex.message)
        }
        assertEquals(
            listOf("hook:startActivity/4@fixtures.ActivityCaller#go", "orig:startActivity/1"),
            events,
        )
    }

    @Test
    fun branchesLoopsSwitchAndTryCatchBehaveLikeTheOriginal() {
        val intents = arrayOf(intent(result = true), intent(fail = true), intent(result = false))
        for (mode in 0..3) {
            Recorder.events.clear()
            val original = env("fixtures.ActivityCaller", rewriteThem = false)
            val expected = original.call(original.create("fixtures.ActivityCaller"), "branchy", intents, mode)
            val originalOrigs = events.filter { it.startsWith("orig:") }

            Recorder.events.clear()
            val rewritten = env("fixtures.ActivityCaller")
            val actual = rewritten.call(rewritten.create("fixtures.ActivityCaller"), "branchy", intents, mode)
            assertEquals("mode $mode result", expected, actual)
            assertEquals("mode $mode originals", originalOrigs, events.filter { it.startsWith("orig:") })
            assertEquals("mode $mode hooks", originalOrigs.size, events.count { it.startsWith("hook:") })
            assertTrue(events.filter { it.startsWith("hook:") }.all { it.endsWith("@fixtures.ActivityCaller#branchy") })
        }
    }

    @Test
    fun lambdaAndConstructorNamesAreBaked() {
        val e = env("fixtures.ActivityCaller")
        val target = e.create("fixtures.ActivityCaller")
        (e.call(target, "lambda", intent()) as Runnable).run()
        e.create("fixtures.ActivityCaller", intent())
        assertEquals(
            listOf(
                "hook:startActivity/4@fixtures.ActivityCaller#lambda\$lambda\$0", "orig:startActivity/1",
                "hook:startActivity/4@fixtures.ActivityCaller#<init>", "orig:startActivity/1",
            ),
            events,
        )
    }

    @Test
    fun contextOwnersAreMatchedAndNonMatchingDescriptorsAreNot() {
        val e = env("fixtures.ContextCaller")
        val caller = e.create("fixtures.ContextCaller")
        e.call(caller, "viaContext", android.content.Context(), intent())
        e.call(caller, "viaWrapper", android.content.ContextWrapper(), intent())
        e.call(caller, "nonMatchingDescriptor", android.content.Context())
        assertEquals(
            listOf(
                "hook:startActivity/4@fixtures.ContextCaller#viaContext", "orig:startActivity/1",
                "hook:startActivity/4@fixtures.ContextCaller#viaWrapper", "orig:startActivity/1",
                "orig:startActivity(String)",
            ),
            events,
        )
    }

    @Test
    fun fragmentSubclassUsesTheFragmentHooks() {
        val e = env("fixtures.FragmentCaller")
        val target = e.create("fixtures.FragmentCaller")
        e.call(target, "go", intent())
        e.call(target, "forResult", intent(), 3)
        assertEquals(
            listOf(
                "hook:startActivity/4@fixtures.FragmentCaller#go", "orig:startActivity/1",
                "hook:startActivityForResult/5@fixtures.FragmentCaller#forResult", "orig:startActivityForResult/2",
            ),
            events,
        )
    }

    @Test
    fun frameworkFragmentSubclassUsesTheFrameworkFragmentHooks() {
        val e = env("fixtures.FrameworkFragmentCaller")
        val target = e.create("fixtures.FrameworkFragmentCaller")
        e.call(target, "go", intent())
        e.call(target, "forResult", intent(), 3)
        assertEquals(
            listOf(
                "hook:startActivity/4@fixtures.FrameworkFragmentCaller#go", "orig:startActivity/1",
                "hook:startActivityForResult/5@fixtures.FrameworkFragmentCaller#forResult", "orig:startActivityForResult/2",
            ),
            events,
        )
    }

    @Test
    fun pendingIntentSendCallSitesUseThePendingIntentHooksAndKeepCanceledExceptionPropagating() {
        val e = env("fixtures.PendingIntentCaller")
        val target = e.create("fixtures.PendingIntentCaller")
        e.call(target, "viaFillIn", android.app.PendingIntent(), android.content.Context(), intent())
        e.call(target, "viaNoArgs", android.app.PendingIntent())
        assertEquals(
            listOf(
                "hook:send/6@fixtures.PendingIntentCaller#viaFillIn", "orig:send/3",
                "hook:send/3@fixtures.PendingIntentCaller#viaNoArgs", "orig:send/0",
            ),
            events,
        )
        Recorder.events.clear()
        try {
            e.call(target, "viaFillIn", android.app.PendingIntent(), android.content.Context(), intent(fail = true))
            fail("expected the original failure to propagate")
        } catch (expected: IllegalStateException) {
            assertEquals("boom", expected.message)
        }
        assertEquals(
            listOf("hook:send/6@fixtures.PendingIntentCaller#viaFillIn", "orig:send/3"),
            events,
        )
    }

    @Test
    fun activitySubclassUsesTheFromChildAndFromFragmentHooks() {
        val e = env("fixtures.ActivityCaller")
        val target = e.create("fixtures.ActivityCaller")
        e.call(target, "fromChild", android.app.Activity(), intent(), 3)
        e.call(target, "fromFragment", android.app.Fragment(), intent(), 4)
        assertEquals(
            listOf(
                "hook:startActivityFromChild/6@fixtures.ActivityCaller#fromChild", "orig:startActivityFromChild/3",
                "hook:startActivityFromFragment/6@fixtures.ActivityCaller#fromFragment", "orig:startActivityFromFragment/3",
            ),
            events,
        )
    }

    @Test
    fun superCallInAnOverrideIsUntouchedAndNotReportedTwice() {
        val e = env("fixtures.OverridingActivity")
        e.call(e.create("fixtures.OverridingActivity"), "go", intent())
        assertEquals(
            listOf("hook:startActivity/4@fixtures.OverridingActivity#go", "orig:startActivity/1"),
            events,
        )
        assertTrue(e.reports.isEmpty())
        val overrideBody = ClassBodies.invokes(e.bytes.getValue("fixtures.OverridingActivity"), "startActivity")
        assertEquals(listOf("INVOKESPECIAL android/app/Activity.startActivity"), overrideBody)
    }

    @Test
    fun unrelatedClassDeclaringTheSameSignatureIsUntouched() {
        val e = env("fixtures.Unrelated")
        e.call(e.create("fixtures.Unrelated"), "go", intent())
        assertEquals(emptyList<String>(), events)
        assertEquals(1, e.loader.loadClass("fixtures.Unrelated").getField("calls").getInt(null))
        assertTrue(e.reports.isEmpty())
    }

    @Test
    fun unknownOwnerIsLeftUntouchedAndReportedOnce() {
        val e = env("fixtures.Unrelated", resolver = ClasspathResolver(unknown = setOf("fixtures/Unrelated")))
        e.call(e.create("fixtures.Unrelated"), "go", intent())
        assertEquals(emptyList<String>(), events)
        assertEquals(
            listOf(UnresolvedCall("fixtures.Unrelated", "go", "fixtures/Unrelated", "startActivity", "(Landroid/content/Intent;)V")),
            e.reports,
        )
    }

    @Test
    fun staticCallsAreNeverRewritten() {
        val e = env("fixtures.StaticCaller")
        e.call(e.create("fixtures.StaticCaller"), "go", intent())
        assertEquals(1, e.loader.loadClass("fixtures.StaticCaller").getField("calls").getInt(null))
        assertEquals(emptyList<String>(), events)
        assertTrue(e.reports.isEmpty())
    }

    @Test
    fun maxStackGrowsByTwoOnlyInMethodsWithARewrite() {
        val original = maxStacks(classBytes("fixtures/ActivityCaller")!!)
        val rewritten = maxStacks(env("fixtures.ActivityCaller").bytes.getValue("fixtures.ActivityCaller"))
        assertEquals(original.keys, rewritten.keys)
        val changed = rewritten.filter { (k, v) -> v != original.getValue(k) }
        for ((key, value) in changed) assertEquals(key, original.getValue(key) + 2, value)
        assertTrue(changed.keys.containsAll(listOf("go(Landroid/content/Intent;)V", "branchy([Landroid/content/Intent;I)I")))
        assertFalse(changed.containsKey("noCalls(I)I"))
        assertFalse(changed.containsKey("<init>()V"))
    }

    @Test
    fun rewritingTwiceIsIdempotent() {
        val once = rewrite(classBytes("fixtures/ActivityCaller")!!)
        val twice = rewrite(once)
        assertArrayEquals(once, twice)
        val e = Env(FixtureLoader(mapOf("fixtures.ActivityCaller" to twice)), emptyList(), emptyMap())
        e.call(e.create("fixtures.ActivityCaller"), "go", intent())
        assertEquals(2, events.size)
    }

    @Test
    fun classesWithoutMatchingCallsPassThroughUnchanged() {
        val raw = classBytes("fixtures/Unrelated")!!
        assertArrayEquals(plainCopy(raw), rewrite(raw))
        val stub = classBytes("android/content/Context")!!
        assertArrayEquals(plainCopy(stub), rewrite(stub))
    }

    @Test
    fun rewrittenFixturesPassStaticVerification() {
        val names = listOf(
            "fixtures.ActivityCaller", "fixtures.ContextCaller", "fixtures.FragmentCaller", "fixtures.FrameworkFragmentCaller",
            "fixtures.PendingIntentCaller", "fixtures.OverridingActivity", "fixtures.Unrelated", "fixtures.StaticCaller",
        )
        val e = env(*names.toTypedArray())
        for (name in names) assertEquals(name, "", staticVerify(e.bytes.getValue(name), e.loader))
    }
}

/** Lists "OPCODE owner.name" of method invocations in the methods named [method]. */
object ClassBodies {
    fun invokes(bytes: ByteArray, method: String): List<String> {
        val result = mutableListOf<String>()
        org.objectweb.asm.ClassReader(bytes).accept(object : org.objectweb.asm.ClassVisitor(org.objectweb.asm.Opcodes.ASM9) {
            override fun visitMethod(a: Int, name: String, d: String, s: String?, e: Array<out String>?) =
                if (name != method) null else object : org.objectweb.asm.MethodVisitor(org.objectweb.asm.Opcodes.ASM9) {
                    override fun visitMethodInsn(op: Int, owner: String, n: String, desc: String, itf: Boolean) {
                        result += "${org.objectweb.asm.util.Printer.OPCODES[op]} $owner.$n"
                    }
                }
        }, 0)
        return result
    }
}
