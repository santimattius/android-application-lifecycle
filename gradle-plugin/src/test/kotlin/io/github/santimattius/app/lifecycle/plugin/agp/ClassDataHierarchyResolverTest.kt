package io.github.santimattius.app.lifecycle.plugin.agp

import com.android.build.api.instrumentation.ClassData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ClassDataHierarchyResolverTest {

    private fun data(name: String, vararg supers: String) = object : ClassData {
        override val className = name
        override val classAnnotations = emptyList<String>()
        override val interfaces = emptyList<String>()
        override val superClasses = supers.toList()
    }

    private val classes = mapOf(
        "com.app.MainActivity" to data("com.app.MainActivity", "androidx.activity.ComponentActivity", "android.app.Activity", "android.content.Context", "java.lang.Object"),
        "android.app.Activity" to data("android.app.Activity", "android.content.Context", "java.lang.Object"),
    )

    @Test
    fun answersTrueForTransitiveSuperclassesUsingDottedNames() {
        val requested = mutableListOf<String>()
        val resolver = ClassDataHierarchyResolver { requested += it; classes[it] }
        assertEquals(true, resolver.isSubtypeOf("com/app/MainActivity", "android/app/Activity"))
        assertEquals(true, resolver.isSubtypeOf("com/app/MainActivity", "android/content/Context"))
        assertEquals(listOf("com.app.MainActivity"), requested.distinct())
    }

    @Test
    fun answersFalseWhenTheChainReachesObjectWithoutTheAncestor() {
        val resolver = ClassDataHierarchyResolver { classes[it] }
        assertEquals(false, resolver.isSubtypeOf("android/app/Activity", "androidx/fragment/app/Fragment"))
    }

    /** AGP truncates superClasses at the first supertype missing from the classpath instead of returning null. */
    @Test
    fun aTruncatedChainIsUndeterminedNotFalse() {
        val truncated = mapOf("com.app.Odd" to data("com.app.Odd", "com.missing.LibActivity"))
        val resolver = ClassDataHierarchyResolver { truncated[it] }
        assertNull(resolver.isSubtypeOf("com/app/Odd", "android/app/Activity"))
        assertEquals(true, resolver.isSubtypeOf("com/app/Odd", "com/missing/LibActivity"))
    }

    @Test
    fun theSameNameIsASubtypeOfItselfWithoutLookingItUp() {
        val resolver = ClassDataHierarchyResolver { error("must not be called") }
        assertTrue(resolver.isSubtypeOf("android/content/Context", "android/content/Context")!!)
    }

    @Test
    fun arraysAndUnknownClassesAreUndetermined() {
        val resolver = ClassDataHierarchyResolver { classes[it] }
        assertNull(resolver.isSubtypeOf("[Lcom/app/MainActivity;", "android/content/Context"))
        assertNull(resolver.isSubtypeOf("com/missing/Thing", "android/content/Context"))
    }

    @Test
    fun neverThrowsWhenTheLoaderFails() {
        val resolver = ClassDataHierarchyResolver { throw IllegalArgumentException("boom") }
        assertNull(resolver.isSubtypeOf("com/app/MainActivity", "android/content/Context"))
    }

    @Test
    fun cachesLookupsIncludingMisses() {
        var calls = 0
        val resolver = ClassDataHierarchyResolver { calls++; classes[it] }
        repeat(3) {
            resolver.isSubtypeOf("com/app/MainActivity", "android/app/Activity")
            resolver.isSubtypeOf("com/missing/Thing", "android/app/Activity")
        }
        assertEquals(2, calls)
        assertFalse(resolver.isSubtypeOf("android/app/Activity", "com/app/MainActivity")!!)
    }
}
