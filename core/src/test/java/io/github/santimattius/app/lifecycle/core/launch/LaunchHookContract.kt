package io.github.santimattius.app.lifecycle.core.launch

import java.io.File

/**
 * The JVM contract the bytecode rewriter targets, read from the single source of truth shared with
 * the Gradle plugin: `gradle-plugin/src/main/resources/.../launch-hooks.txt`. Unit tests run with
 * the module directory as working directory, hence the relative path.
 *
 * Every hook is `public static` on its hook class, takes the original receiver first and
 * `String callerClass, String callerMethod` last, and returns what the original method returns.
 */
object LaunchHookContract {

    const val CONTEXT_ACTIVITY_CLASS = "io.github.santimattius.app.lifecycle.core.LaunchHooks"
    const val FRAGMENT_CLASS = "io.github.santimattius.app.lifecycle.core.FragmentLaunchHooks"

    const val FRAMEWORK_FRAGMENT_CLASS = "io.github.santimattius.app.lifecycle.core.FrameworkFragmentLaunchHooks"

    const val PENDING_INTENT_CLASS = "io.github.santimattius.app.lifecycle.core.PendingIntentLaunchHooks"

    val TABLE_FILE = File(
        "../gradle-plugin/src/main/resources/io/github/santimattius/app/lifecycle/plugin/launch-hooks.txt",
    )

    /** One table row; [owner] and [receiver] are dotted/internal names respectively. */
    data class Hook(
        val receiver: String,
        val originalName: String,
        val originalDescriptor: String,
        val owner: String,
        val name: String,
        val descriptor: String,
    )

    val hooks: List<Hook> by lazy {
        TABLE_FILE.readLines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }.map { line ->
            val c = line.split(Regex("\\s+"))
            require(c.size == 6) { "malformed table line: $line" }
            Hook(c[0], c[1], c[2], c[3].replace('/', '.'), c[4], c[5])
        }
    }

    val contextAndActivity: List<Hook> get() = hooks.filter { it.owner == CONTEXT_ACTIVITY_CLASS }

    val fragment: List<Hook> get() = hooks.filter { it.owner == FRAGMENT_CLASS }

    val frameworkFragment: List<Hook> get() = hooks.filter { it.owner == FRAMEWORK_FRAGMENT_CLASS }

    val pendingIntent: List<Hook> get() = hooks.filter { it.owner == PENDING_INTENT_CLASS }
}
