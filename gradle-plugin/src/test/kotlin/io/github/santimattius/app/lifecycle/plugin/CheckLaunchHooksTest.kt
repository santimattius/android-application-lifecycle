package io.github.santimattius.app.lifecycle.plugin

import io.github.santimattius.app.lifecycle.plugin.rewrite.HookTable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.objectweb.asm.ClassWriter
import org.objectweb.asm.Opcodes
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class CheckLaunchHooksTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun zip(file: File, vararg entries: Pair<String, ByteArray>): File {
        ZipOutputStream(file.outputStream()).use { out ->
            entries.forEach { (name, bytes) -> out.putNextEntry(ZipEntry(name)); out.write(bytes); out.closeEntry() }
        }
        return file
    }

    private fun zipBytes(vararg names: String): ByteArray = ByteArrayOutputStream().also { bos ->
        ZipOutputStream(bos).use { out -> names.forEach { out.putNextEntry(ZipEntry(it)); out.closeEntry() } }
    }.toByteArray()

    @Test
    fun findsTheClassInAJar() {
        val jar = zip(tmp.newFile("a.jar"), HOOKS_CLASS_ENTRY to ByteArray(0))
        assertTrue(classpathHasHooks(listOf(jar)))
    }

    @Test
    fun findsTheClassInsideAnAarsClassesJar() {
        val aar = zip(
            tmp.newFile("lib.aar"),
            "AndroidManifest.xml" to ByteArray(0),
            "classes.jar" to zipBytes("com/x/Y.class", HOOKS_CLASS_ENTRY),
            "R.txt" to ByteArray(0),
        )
        assertTrue(classpathHasHooks(listOf(aar)))
    }

    @Test
    fun missingEverywhereIsFalse() {
        val jar = zip(tmp.newFile("a.jar"), "com/x/Y.class" to ByteArray(0))
        val aar = zip(tmp.newFile("lib.aar"), "classes.jar" to zipBytes("com/x/Y.class"), "R.txt" to ByteArray(0))
        assertFalse(classpathHasHooks(listOf(jar, aar, File(tmp.root, "absent.jar"), tmp.newFolder("dir"))))
    }

    @Test
    fun aFileThatIsNotAZipIsIgnored() {
        assertFalse(classpathHasHooks(listOf(tmp.newFile("junk.jar").apply { writeText("not a zip") })))
    }

    private val rules = HookTable.default().rules
    private val core = "io/github/santimattius/app/lifecycle/core/"

    /** A class with one `public static` no-op method per `name+descriptor`, as `owner -> methods`. */
    private fun classBytes(owner: String, methods: Collection<String>, access: Int = Opcodes.ACC_PUBLIC or Opcodes.ACC_STATIC): ByteArray {
        val cw = ClassWriter(0)
        cw.visit(Opcodes.V11, Opcodes.ACC_PUBLIC, owner, null, "java/lang/Object", null)
        methods.forEach {
            cw.visitMethod(access, it.substringBefore('('), "(" + it.substringAfter('('), null, null).apply {
                visitCode(); visitInsn(Opcodes.RETURN); visitMaxs(0, 0); visitEnd()
            }
        }
        cw.visitEnd()
        return cw.toByteArray()
    }

    /** A core jar holding every hook class of the table, minus anything [drop] removes. */
    private fun coreJar(
        name: String = "core.jar",
        dropMethod: (HookTableRow) -> Boolean = { false },
        dropClass: (String) -> Boolean = { false },
        access: Int = Opcodes.ACC_PUBLIC or Opcodes.ACC_STATIC,
    ): File {
        val entries = rules.groupBy { it.hookOwner }.filterKeys { !dropClass(it) }.map { (owner, rows) ->
            val methods = rows.filterNot { dropMethod(HookTableRow(it.hookOwner, it.hookMethod, it.hookDescriptor)) }
                .map { it.hookMethod + it.hookDescriptor }
            "$owner.class" to classBytes(owner, methods, access)
        }
        return zip(tmp.newFile(name), *entries.toTypedArray())
    }

    private data class HookTableRow(val owner: String, val method: String, val descriptor: String)

    @Test
    fun everyHookPresentPasses() {
        val missing = missingHooks(listOf(coreJar()), rules)
        assertTrue(missing.classes.toString() + missing.methods, missing.isEmpty())
    }

    @Test
    fun everyHookPresentInAnAarsClassesJarPasses() {
        val inner = ByteArrayOutputStream().also { bos ->
            ZipOutputStream(bos).use { out ->
                rules.groupBy { it.hookOwner }.forEach { (owner, rows) ->
                    out.putNextEntry(ZipEntry("$owner.class"))
                    out.write(classBytes(owner, rows.map { it.hookMethod + it.hookDescriptor }))
                    out.closeEntry()
                }
            }
        }.toByteArray()
        val aar = zip(tmp.newFile("core.aar"), "classes.jar" to inner, "R.txt" to ByteArray(0))
        assertTrue(missingHooks(listOf(aar), rules).isEmpty())
    }

    @Test
    fun aMissingMethodIsNamed() {
        val jar = coreJar(dropMethod = { it.owner == core + "PendingIntentLaunchHooks" && it.descriptor.startsWith("(Landroid/app/PendingIntent;Ljava/lang/String;") })
        val missing = missingHooks(listOf(jar), rules)
        assertEquals(emptyList<String>(), missing.classes)
        assertEquals(
            listOf("io.github.santimattius.app.lifecycle.core.PendingIntentLaunchHooks.send (Landroid/app/PendingIntent;Ljava/lang/String;Ljava/lang/String;)V"),
            missing.methods,
        )
        val message = missing.message(":app")
        assertTrue(message, "PendingIntentLaunchHooks.send (Landroid/app/PendingIntent;Ljava/lang/String;Ljava/lang/String;)V" in message)
        assertTrue(message, "plugin and :core versions must match" in message)
        assertTrue(message, "same version (tag)" in message)
    }

    @Test
    fun aMissingClassIsNamedOnceAndItsMethodsAreNotListed() {
        val missing = missingHooks(listOf(coreJar(dropClass = { it == core + "FragmentLaunchHooks" })), rules)
        assertEquals(listOf("io.github.santimattius.app.lifecycle.core.FragmentLaunchHooks"), missing.classes)
        assertEquals(emptyList<String>(), missing.methods)
        assertTrue(missing.message(":app").contains("io.github.santimattius.app.lifecycle.core.FragmentLaunchHooks"))
    }

    @Test
    fun aWrongDescriptorCountsAsMissing() {
        val row = rules.first { it.hookOwner == core + "LaunchHooks" && it.hookMethod == "startActivity" }
        val owner = core + "LaunchHooks"
        val methods = rules.filter { it.hookOwner == owner && it != row }.map { it.hookMethod + it.hookDescriptor } +
            // Same name, different parameters: the old hook shape without the caller strings.
            ("startActivity" + row.hookDescriptor.replace("Ljava/lang/String;Ljava/lang/String;", ""))
        val others = rules.groupBy { it.hookOwner }.filterKeys { it != owner }
            .map { (o, rows) -> "$o.class" to classBytes(o, rows.map { it.hookMethod + it.hookDescriptor }) }
        val jar = zip(tmp.newFile("old.jar"), "$owner.class" to classBytes(owner, methods), *others.toTypedArray())
        val missing = missingHooks(listOf(jar), rules)
        assertEquals(listOf("io.github.santimattius.app.lifecycle.core.LaunchHooks.startActivity ${row.hookDescriptor}"), missing.methods)
    }

    @Test
    fun aNonStaticMethodCountsAsMissing() {
        val missing = missingHooks(listOf(coreJar(access = Opcodes.ACC_PUBLIC)), rules)
        assertEquals(rules.size, missing.methods.size)
    }

    @Test
    fun hooksSpreadOverSeveralJarsAreFound() {
        val groups = rules.groupBy { it.hookOwner }.entries.toList()
        val a = zip(tmp.newFile("a.jar"), *groups.take(2).map { (o, r) -> "$o.class" to classBytes(o, r.map { it.hookMethod + it.hookDescriptor }) }.toTypedArray())
        val b = zip(tmp.newFile("b.jar"), *groups.drop(2).map { (o, r) -> "$o.class" to classBytes(o, r.map { it.hookMethod + it.hookDescriptor }) }.toTypedArray())
        assertTrue(missingHooks(listOf(a, b), rules).isEmpty())
    }

    @Test
    fun anEmptyClasspathMissesEveryHookClass() {
        val missing = missingHooks(listOf(File(tmp.root, "absent.jar")), rules)
        assertEquals(rules.map { it.hookOwner }.distinct().size, missing.classes.size)
    }
}
