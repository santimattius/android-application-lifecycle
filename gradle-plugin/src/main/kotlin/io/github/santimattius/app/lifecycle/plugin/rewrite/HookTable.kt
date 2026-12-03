package io.github.santimattius.app.lifecycle.plugin.rewrite

import org.objectweb.asm.Type

/**
 * One call-site rewrite: calls of [method] [descriptor] whose static owner is [receiverOwner] or a
 * subtype become `invokestatic` [hookOwner].[hookMethod] [hookDescriptor]. All names are JVM
 * internal names.
 */
data class HookRule(
    val receiverOwner: String,
    val method: String,
    val descriptor: String,
    val hookOwner: String,
    val hookMethod: String,
    val hookDescriptor: String,
)

/**
 * The rewrite table, loaded from `launch-hooks.txt`: the single source of truth shared with the
 * `:core` contract test, which checks every row against the real hooks by reflection.
 *
 * Every [receiverOwner][HookRule.receiverOwner] is a class (Context, Activity, androidx Fragment),
 * never an interface, so only `INVOKEVIRTUAL` call sites can match.
 */
class HookTable(val rules: List<HookRule>) {

    /** method name -> descriptor -> rules; two lookups, no String concatenation per call site. */
    private val byMethod: Map<String, Map<String, List<HookRule>>> =
        rules.groupBy { it.method }.mapValues { (_, rows) -> rows.groupBy { it.descriptor } }

    /** SHA-256 over the parsed rules in table order (comments and whitespace do not matter), for cache invalidation. */
    val fingerprint: String by lazy {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        rules.forEach { digest.update("${it.receiverOwner} ${it.method} ${it.descriptor} ${it.hookOwner} ${it.hookMethod} ${it.hookDescriptor}\n".toByteArray()) }
        digest.digest().joinToString("") { "%02x".format(it) }
    }

    /** Rules whose original method has this name and descriptor, in table order. */
    fun candidates(method: String, descriptor: String): List<HookRule> =
        byMethod[method]?.get(descriptor) ?: emptyList()

    companion object {
        const val RESOURCE = "/io/github/santimattius/app/lifecycle/plugin/launch-hooks.txt"
        private const val STRING = "Ljava/lang/String;"

        private val WHITESPACE = Regex("\\s+")

        private val DEFAULT: HookTable by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
            val stream = HookTable::class.java.getResourceAsStream(RESOURCE)
                ?: error("missing resource $RESOURCE")
            parse(stream.use { it.readBytes().toString(Charsets.UTF_8) })
        }

        /** The bundled table, parsed once; safe to call from any thread. */
        fun default(): HookTable = DEFAULT

        private fun isValidMethodDescriptor(descriptor: String): Boolean = try {
            descriptor.startsWith("(") &&
                Type.getMethodDescriptor(
                    Type.getReturnType(descriptor),
                    *Type.getArgumentTypes(descriptor),
                ) == descriptor
        } catch (e: RuntimeException) {
            false
        }

        /** Parses the six column format; throws [IllegalArgumentException] naming the offending line. */
        fun parse(text: String): HookTable {
            val seen = HashSet<Triple<String, String, String>>()
            val rules = text.lines().withIndex().mapNotNull { (index, raw) ->
                val line = raw.trim()
                if (line.isEmpty() || line.startsWith("#")) return@mapNotNull null
                val columns = line.split(WHITESPACE)
                require(columns.size == 6) { "line ${index + 1}: expected 6 columns but found ${columns.size}" }
                val (owner, method, descriptor, hookOwner, hookMethod, hookDescriptor) = columns
                require(isValidMethodDescriptor(descriptor)) {
                    "line ${index + 1}: malformed method descriptor $descriptor"
                }
                require(seen.add(Triple(owner, method, descriptor))) {
                    "line ${index + 1}: duplicate rule for $owner.$method$descriptor"
                }
                val expected = "(L$owner;" + descriptor.substringBefore(')').substring(1) + STRING + STRING + ")" +
                    descriptor.substringAfter(')')
                require(hookDescriptor == expected) {
                    "line ${index + 1}: hook descriptor $hookDescriptor must be $expected"
                }
                HookRule(owner, method, descriptor, hookOwner, hookMethod, hookDescriptor)
            }
            return HookTable(rules)
        }

        private operator fun <T> List<T>.component6(): T = this[5]
    }
}
