package io.github.santimattius.app.lifecycle.plugin

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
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
}
