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
import org.gradle.work.DisableCachingByDefault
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
