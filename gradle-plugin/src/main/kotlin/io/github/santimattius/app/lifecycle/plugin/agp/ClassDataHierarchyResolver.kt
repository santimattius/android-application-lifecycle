package io.github.santimattius.app.lifecycle.plugin.agp

import com.android.build.api.instrumentation.ClassData
import io.github.santimattius.app.lifecycle.plugin.rewrite.HierarchyResolver

/**
 * [HierarchyResolver] backed by AGP's class data. [loadClassData] takes dotted names (AGP throws on
 * a slash) and returns null for classes missing from the runtime classpath.
 *
 * Answers: the same name is a subtype of itself; an array or an unknown class is null; otherwise
 * true when the owner's transitive superclasses contain the ancestor, false when they do not and the
 * chain is complete (ends in `java.lang.Object`), null when AGP truncated the chain. Never throws.
 *
 * Holds a per-instance cache, so create one per visited class (AGP visits a class on one thread).
 */
class ClassDataHierarchyResolver(
    private val loadClassData: (String) -> ClassData?,
) : HierarchyResolver {

    private val cache = HashMap<String, List<String>?>()

    override fun isSubtypeOf(owner: String, ancestor: String): Boolean? {
        if (owner == ancestor) return true
        if (owner.startsWith("[")) return null
        // getOrPut would treat a cached null (unknown class) as absent and look it up again.
        val superClasses = if (cache.containsKey(owner)) {
            cache[owner]
        } else {
            superClassesOf(owner).also { cache[owner] = it }
        } ?: return null
        if (ancestor.replace('/', '.') in superClasses) return true
        // AGP does not return null for a class whose chain passes through a supertype missing from the
        // classpath: it truncates superClasses at that supertype. A complete chain ends in Object.
        return if (superClasses.lastOrNull() == "java.lang.Object") false else null
    }

    private fun superClassesOf(owner: String): List<String>? = try {
        loadClassData(owner.replace('/', '.'))?.superClasses
    } catch (e: Exception) {
        null
    }
}
