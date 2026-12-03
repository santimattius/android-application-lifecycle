package io.github.santimattius.app.lifecycle.plugin.rewrite

/** Packages never instrumented: the hooks' own runtime and the plugin itself (internal names). */
private val BUILT_IN_EXCLUDED_PREFIXES = listOf(
    "io/github/santimattius/app/lifecycle/core/",
    "io/github/santimattius/app/lifecycle/plugin/",
)

/**
 * Decides which classes go through [LaunchRewriter]. The prefixes are packages, given with dots or
 * slashes, and are normalized once to end with `/`, so `com.foo` excludes `com/foo/Bar` but not
 * `com/foobar/Baz`. A blank prefix is rejected with [IllegalArgumentException]: it would exclude
 * everything or nothing by accident. The built-in exclusions always apply: the runtime must stay
 * untouched because its hooks perform the very calls the rewriter would redirect into themselves.
 *
 * Immutable and thread-safe.
 */
class InstrumentationFilter(extraExcludedPrefixes: Collection<String> = emptyList()) {

    private val excluded: List<String> = BUILT_IN_EXCLUDED_PREFIXES + extraExcludedPrefixes.map(::normalize)

    /** [className] may use dots or slashes. */
    fun shouldInstrument(className: String): Boolean {
        val name = className.replace('.', '/')
        return excluded.none { name.startsWith(it) }
    }

    private fun normalize(prefix: String): String {
        val slashed = prefix.trim().replace('.', '/')
        require(slashed.any { it != '/' }) { "excluded prefix must not be blank: '$prefix'" }
        return if (slashed.endsWith("/")) slashed else "$slashed/"
    }
}

/** One-off form of [InstrumentationFilter.shouldInstrument]; prefer the filter object in hot paths. */
fun shouldInstrument(className: String, extraExcludedPrefixes: Collection<String> = emptyList()): Boolean =
    InstrumentationFilter(extraExcludedPrefixes).shouldInstrument(className)
