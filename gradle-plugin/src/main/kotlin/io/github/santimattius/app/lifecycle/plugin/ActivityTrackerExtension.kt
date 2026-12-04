package io.github.santimattius.app.lifecycle.plugin

import io.github.santimattius.app.lifecycle.plugin.rewrite.InstrumentationFilter
import org.gradle.api.GradleException
import org.gradle.api.provider.Property
import org.gradle.api.provider.SetProperty

/**
 * The `activityTracker { }` DSL.
 *
 * Scope: only the main variants of an application module are instrumented. Unit-test and
 * androidTest components are not, and dynamic-feature modules are not supported. A call whose
 * receiver type cannot be resolved against the classpath (for example a supertype missing from it)
 * is left untouched, never guessed; each such owner is reported once at WARN level.
 *
 *  Values are read lazily: `enabled`, `includeReleaseVariants` and
 * `instrumentDependencies` when AGP creates the variants (after the build script has run),
 * `excludes` only when a class is transformed, as a task input of the instrumentation.
 */
abstract class ActivityTrackerExtension {

    /** Master switch. When false no variant is instrumented. Default true. */
    abstract val enabled: Property<Boolean>

    /** When false (default) only debuggable variants are instrumented. */
    abstract val includeReleaseVariants: Property<Boolean>

    /** When true (default) dependency classes are instrumented too (scope ALL), otherwise only this project (PROJECT). */
    abstract val instrumentDependencies: Property<Boolean>

    /**
     * Package prefixes (dots or slashes) whose classes are never rewritten. Starts with
     * [DEFAULT_EXCLUDES]; `excludes.add(...)` extends them and `excludes.set(...)` replaces them. The
     * runtime package `io.github.santimattius.app.lifecycle.core` is always excluded on top of this.
     */
    abstract val excludes: SetProperty<String>

    init {
        enabled.convention(true)
        includeReleaseVariants.convention(false)
        instrumentDependencies.convention(true)
        // addAll, not convention: a convention is dropped by the first `add`.
        excludes.addAll(DEFAULT_EXCLUDES)
    }

    companion object {
        const val NAME = "activityTracker"

        /** Frameworks that never start the app's own activities and are expensive to scan. */
        val DEFAULT_EXCLUDES: List<String> = listOf(
            "androidx.compose",
            "kotlin",
            "kotlinx",
            "org.jetbrains",
        )
    }
}

/**
 * Fails at configuration time with a clear message for a blank package prefix, instead of an
 * `IllegalArgumentException` deep inside an AGP worker.
 */
internal fun validateExcludes(excludes: Collection<String>) {
    try {
        InstrumentationFilter(excludes)
    } catch (e: IllegalArgumentException) {
        throw GradleException("activityTracker.excludes is invalid: ${e.message}", e)
    }
}

/** True when a variant must be instrumented; the debuggable flag is a plain value of the variant API. */
internal fun shouldInstrumentVariant(enabled: Boolean, includeReleaseVariants: Boolean, debuggable: Boolean): Boolean =
    enabled && (debuggable || includeReleaseVariants)
