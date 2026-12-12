package io.github.santimattius.app.lifecycle.plugin

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Classpath
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.TaskAction
import io.github.santimattius.app.lifecycle.plugin.rewrite.HookRule
import io.github.santimattius.app.lifecycle.plugin.rewrite.HookTable
import org.gradle.work.DisableCachingByDefault
import org.objectweb.asm.ClassReader
import org.objectweb.asm.Opcodes
import java.io.File
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream

/** Internal name of the runtime class every rewritten call site points at. */
internal const val HOOKS_CLASS_ENTRY = "io/github/santimattius/app/lifecycle/core/LaunchHooks.class"

/**
 * Fails the build when the variant's runtime classpath has no `LaunchHooks`. It runs at execution
 * time, so no configuration is resolved while configuring, and before the class transform. It lives
 * in a task, not in the ASM visitor: for a dependency jar AGP's `ClassContext` only sees that jar's
 * own classpath, so the visitor cannot tell whether the application as a whole has the runtime.
 */
@DisableCachingByDefault(because = "A scan of a classpath that is cheaper than restoring a cache entry")
abstract class CheckLaunchHooksTask : DefaultTask() {

    /** Directories, jars and aars of the variant's runtime classpath. */
    @get:Classpath
    abstract val runtimeClasspath: ConfigurableFileCollection

    /** Path of the owning project, captured at configuration time for the failure message. */
    @get:Input
    abstract val projectPath: Property<String>

    /** Fingerprint of the bundled rewrite table, so a different table never reuses a previous result. */
    @get:Input
    abstract val hookTableFingerprint: Property<String>

    /** Written on success so the task is up to date until the classpath changes. */
    @get:OutputFile
    abstract val marker: RegularFileProperty

    @TaskAction
    fun check() {
        if (!classpathHasHooks(runtimeClasspath.files)) {
            throw GradleException(
                "Launch tracking is enabled for ${projectPath.get()} but the runtime class " +
                    "${HOOKS_CLASS_ENTRY.removeSuffix(".class").replace('/', '.')} is not on its runtime " +
                    "classpath. Add the :core dependency (implementation(project(\":core\")) or its published " +
                    "artifact) to this module, or disable the rewrite with activityTracker { enabled.set(false) }.",
            )
        }
        val missing = missingHooks(runtimeClasspath.files, HookTable.default().rules)
        if (!missing.isEmpty()) {
            throw GradleException(missing.message(projectPath.get()))
        }
        marker.get().asFile.apply { parentFile.mkdirs() }.writeText("ok\n")
    }
}

/**
 * True when any jar or aar (its nested `classes.jar` counts) contains the hooks class. The view the
 * task reads is filtered to `android-classes-jar`, so only jar files arrive (observed for a project
 * Android library and for external jars); a path that is not a file is ignored.
 */
internal fun classpathHasHooks(files: Collection<File>): Boolean = files.any { file ->
    file.isFile && try {
        ZipFile(file).use { zip ->
            zip.getEntry(HOOKS_CLASS_ENTRY) != null || zip.getEntry("classes.jar")?.let { nested ->
                // An aar nests its classes in classes.jar; scan that one jar's entry names.
                ZipInputStream(zip.getInputStream(nested)).use { inner -> inner.hasEntry(HOOKS_CLASS_ENTRY) }
            } == true
        }
    } catch (e: java.util.zip.ZipException) {
        false
    }
}

private fun ZipInputStream.hasEntry(name: String): Boolean {
    while (true) {
        val entry = nextEntry ?: return false
        if (entry.name == name) return true
    }
}

/** Hook classes and `name+descriptor` methods that rows of the rewrite table need but the classpath lacks. */
internal class MissingHooks(
    /** Dotted names of required hook classes that no jar of the classpath contains. */
    val classes: List<String>,
    /** `Class.method descriptor` of required hook methods missing from a class that is present. */
    val methods: List<String>,
) {
    fun isEmpty(): Boolean = classes.isEmpty() && methods.isEmpty()

    fun message(projectPath: String): String = buildString {
        append("Launch tracking is enabled for $projectPath but the :core runtime on its classpath is missing ")
        append("hooks that this plugin version rewrites calls to, so the app would crash at run time with ")
        append("NoClassDefFoundError or NoSuchMethodError. The plugin and :core versions must match.")
        if (classes.isNotEmpty()) append("\nMissing hook classes:").also { classes.forEach { append("\n  - $it") } }
        if (methods.isNotEmpty()) append("\nMissing hook methods:").also { methods.forEach { append("\n  - $it") } }
        append("\nFix: use the same version (tag) for the io.github.santimattius.activity-tracker plugin and the ")
        append(":core dependency, or disable the rewrite with activityTracker { enabled.set(false) }.")
    }
}

/**
 * Compares every hook (class, method, descriptor, public static) the [rules] rewrite to against the
 * classes found on [files], reading class bytes with ASM and never loading them. Like the runtime,
 * the first class with a given name on the classpath wins. Every row is required, not only those the
 * app's code could trigger: `:core` ships all hook classes together, so a partial match means skew.
 */
internal fun missingHooks(files: Collection<File>, rules: List<HookRule>): MissingHooks {
    val required = rules.groupBy({ it.hookOwner }, { it.hookMethod + it.hookDescriptor })
    val found = HashMap<String, Set<String>>()
    for (file in files) {
        if (!file.isFile || found.size == required.size) continue
        try {
            ZipFile(file).use { zip ->
                zip.entries().asSequence().filter { !it.isDirectory }.forEach { entry ->
                    val owner = entry.name.removeSuffix(".class")
                    if (entry.name.endsWith(".class") && owner in required && owner !in found) {
                        found[owner] = zip.getInputStream(entry).use { staticMethods(it.readBytes()) }
                    }
                }
                zip.getEntry("classes.jar")?.let { nested ->
                    ZipInputStream(zip.getInputStream(nested)).use { inner ->
                        while (true) {
                            val entry = inner.nextEntry ?: break
                            val owner = entry.name.removeSuffix(".class")
                            if (entry.name.endsWith(".class") && owner in required && owner !in found) {
                                found[owner] = staticMethods(inner.readBytes())
                            }
                        }
                    }
                }
            }
        } catch (e: java.util.zip.ZipException) {
            // Not a zip: ignored, as in classpathHasHooks.
        }
    }
    val classes = required.keys.filter { it !in found }.map { it.replace('/', '.') }
    val methods = required.flatMap { (owner, wanted) ->
        val present = found[owner] ?: return@flatMap emptyList()
        wanted.filter { it !in present }.distinct().map { "${owner.replace('/', '.')}.${it.substringBefore('(')} (${it.substringAfter('(')}" }
    }
    return MissingHooks(classes, methods)
}

/** `name+descriptor` of the public static methods of a class file. */
private fun staticMethods(bytes: ByteArray): Set<String> {
    val methods = HashSet<String>()
    val reader = ClassReader(bytes)
    reader.accept(
        object : org.objectweb.asm.ClassVisitor(Opcodes.ASM9) {
            override fun visitMethod(
                access: Int, name: String, descriptor: String, signature: String?, exceptions: Array<out String>?,
            ): org.objectweb.asm.MethodVisitor? {
                if (access and Opcodes.ACC_STATIC != 0 && access and Opcodes.ACC_PUBLIC != 0) methods += name + descriptor
                return null
            }
        },
        ClassReader.SKIP_CODE or ClassReader.SKIP_DEBUG or ClassReader.SKIP_FRAMES,
    )
    return methods
}
