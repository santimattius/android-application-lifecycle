package io.github.santimattius.app.lifecycle.plugin.rewrite

import android.content.Intent
import fixtures.Recorder
import java.io.File
import java.lang.reflect.InvocationTargetException
import javax.tools.ToolProvider
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.objectweb.asm.ClassReader
import org.objectweb.asm.ClassWriter
import org.objectweb.asm.Opcodes

class LaunchRewriterEdgeCasesTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Before
    fun clear() = Recorder.events.clear()

    private fun invoke(loader: ClassLoader, className: String, method: String, vararg args: Any?): Any? {
        val c = loader.loadClass(className)
        val target = c.getDeclaredConstructor().newInstance()
        val m = c.methods.first { it.name == method && it.parameterCount == args.size }
        return try {
            m.invoke(target, *args)
        } catch (e: InvocationTargetException) {
            throw e.targetException
        }
    }

    @Test
    fun arrayOwnerIsUntouched() {
        val cw = ClassWriter(ClassWriter.COMPUTE_MAXS)
        cw.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, "gen/ArrayOwner", null, "java/lang/Object", null)
        val mv = cw.visitMethod(Opcodes.ACC_PUBLIC, "m", "([Landroid/app/Activity;Landroid/content/Intent;)V", null, null)
        mv.visitCode()
        mv.visitVarInsn(Opcodes.ALOAD, 1)
        mv.visitVarInsn(Opcodes.ALOAD, 2)
        mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "[Landroid/app/Activity;", "startActivity", "(Landroid/content/Intent;)V", false)
        mv.visitInsn(Opcodes.RETURN)
        mv.visitMaxs(0, 0)
        mv.visitEnd()
        cw.visitEnd()
        val reports = mutableListOf<UnresolvedCall>()
        val original = cw.toByteArray()
        val rewritten = rewrite(original, ClasspathResolver(), { reports += it })
        assertArrayEquals(plainCopy(original), rewritten)
        assertTrue(reports.isEmpty())
    }

    @Test
    fun contextSubtypesBeyondActivityAreRewritten() {
        val bytes = rewrite(classBytes("fixtures/ThemeCaller")!!)
        val loader = FixtureLoader(mapOf("fixtures.ThemeCaller" to bytes))
        invoke(loader, "fixtures.ThemeCaller", "viaTheme", android.view.ContextThemeWrapper(), Intent())
        invoke(loader, "fixtures.ThemeCaller", "viaApplication", android.app.Application(), Intent())
        assertEquals(
            listOf(
                "hook:startActivity/4@fixtures.ThemeCaller#viaTheme", "orig:startActivity/1",
                "hook:startActivity/4@fixtures.ThemeCaller#viaApplication", "orig:startActivity/1",
            ),
            Recorder.events.toList(),
        )
    }

    @Test
    fun interfaceOwnerIsUntouchedAndNotReported() {
        val reports = mutableListOf<UnresolvedCall>()
        val original = classBytes("fixtures/InterfaceCaller")!!
        val rewritten = rewrite(original, ClasspathResolver(unknown = setOf("fixtures/Launcher")), { reports += it })
        assertArrayEquals(plainCopy(original), rewritten)
        assertTrue("INVOKEINTERFACE is never examined", reports.isEmpty())
    }

    @Test
    fun release8ClassVersion52IsRewrittenAndVerified() {
        val src = tmp.newFolder("src")
        val out = tmp.newFolder("out")
        File(src, "Rel8.java").writeText(
            """
            import android.app.Activity;
            import android.content.Intent;
            public class Rel8 extends Activity {
                public int run(Intent[] intents) {
                    int n = 0;
                    for (Intent i : intents) {
                        try {
                            if (startActivityIfNeeded(i, 1)) { n += 1; } else { startActivity(i); n += 10; }
                        } catch (IllegalStateException e) { n += 100; }
                    }
                    return n;
                }
            }
            """.trimIndent(),
        )
        val compiler = ToolProvider.getSystemJavaCompiler()
        val status = compiler.run(
            null, null, null, "--release", "8", "-cp", System.getProperty("java.class.path"),
            "-d", out.path, File(src, "Rel8.java").path,
        )
        assertEquals(0, status)
        val original = File(out, "Rel8.class").readBytes()
        assertEquals(52, ClassReader(original).readUnsignedShort(6))
        val rewritten = rewrite(original, ClasspathResolver(extra = mapOf("Rel8" to original)))
        val loader = FixtureLoader(mapOf("Rel8" to rewritten))
        assertEquals("", staticVerify(rewritten, loader))
        val intents = arrayOf(Intent().also { it.result = true }, Intent(), Intent().also { it.fail = true })
        assertEquals(111, invoke(loader, "Rel8", "run", intents))
        assertEquals(4, Recorder.events.count { it.startsWith("hook:") })
    }

    @Test
    fun expandFramesReaderModeProducesEquivalentVerifiedClasses() {
        val raw = classBytes("fixtures/ActivityCaller")!!
        val expanded = rewrite(raw, readerFlags = ClassReader.EXPAND_FRAMES)
        val loader = FixtureLoader(mapOf("fixtures.ActivityCaller" to expanded))
        assertEquals("", staticVerify(expanded, loader))
        val intents = arrayOf(Intent().also { it.result = true }, Intent().also { it.fail = true }, Intent())
        val c = loader.loadClass("fixtures.ActivityCaller")
        val result = c.getMethod("branchy", Array<Intent>::class.java, Int::class.javaPrimitiveType)
            .invoke(c.getDeclaredConstructor().newInstance(), intents, 3)
        val copied = FixtureLoader(mapOf("fixtures.ActivityCaller" to rewrite(raw))).loadClass("fixtures.ActivityCaller")
        val expected = copied.getMethod("branchy", Array<Intent>::class.java, Int::class.javaPrimitiveType)
            .invoke(copied.getDeclaredConstructor().newInstance(), intents, 3)
        assertEquals(expected, result)
    }
}
