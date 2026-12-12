package io.github.santimattius.app.lifecycle.core.launch

import io.github.santimattius.app.lifecycle.core.launch.LaunchHookContract.Hook
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pins the assumption that internal top level Kotlin functions compile to public static, unmangled
 * JVM methods with the documented descriptors. If it fails, fall back to a `@JvmStatic` object
 * annotated with `@RestrictTo(LIBRARY_GROUP)`.
 */
class LaunchHooksContractTest {

    private fun descriptor(method: Method): String {
        fun type(clazz: Class<*>): String = when {
            clazz.isArray -> "[" + type(clazz.componentType!!)
            clazz == Void.TYPE -> "V"
            clazz == Boolean::class.javaPrimitiveType -> "Z"
            clazz == Int::class.javaPrimitiveType -> "I"
            clazz.isPrimitive -> error("unexpected primitive $clazz")
            else -> "L" + clazz.name.replace('.', '/') + ";"
        }
        return method.parameterTypes.joinToString("", "(", ")") { type(it) } + type(method.returnType)
    }

    private fun assertHooksExist(hooks: List<Hook>) {
        for (hook in hooks) {
            val clazz = Class.forName(hook.owner)
            val method = clazz.declaredMethods.firstOrNull {
                it.name == hook.name && descriptor(it) == hook.descriptor
            }
            assertNotNull("missing ${hook.owner}.${hook.name}${hook.descriptor}", method)
            assertTrue("not public static: $method", Modifier.isPublic(method!!.modifiers) && Modifier.isStatic(method.modifiers))
        }
    }

    private fun assertNoExtraHooks(owner: String, hooks: List<Hook>) {
        val actual = Class.forName(owner).declaredMethods
            .filter { Modifier.isPublic(it.modifiers) }
            .map { "${it.name}${descriptor(it)}" }
            .sorted()
        assertEquals(hooks.map { "${it.name}${it.descriptor}" }.sorted(), actual)
    }

    @Test
    fun tableCoversTheDocumentedThirtyEightHooksAndOnlyThoseHookClasses() {
        assertEquals(20, LaunchHookContract.contextAndActivity.size)
        assertEquals(5, LaunchHookContract.fragment.size)
        assertEquals(5, LaunchHookContract.frameworkFragment.size)
        assertEquals(8, LaunchHookContract.pendingIntent.size)
        assertEquals(38, LaunchHookContract.hooks.size)
    }

    @Test
    fun contextAndActivityHooksArePublicStaticWithTheDocumentedDescriptors() {
        assertHooksExist(LaunchHookContract.contextAndActivity)
        assertNoExtraHooks(LaunchHookContract.CONTEXT_ACTIVITY_CLASS, LaunchHookContract.contextAndActivity)
    }

    @Test
    fun fragmentHooksArePublicStaticWithTheDocumentedDescriptors() {
        assertHooksExist(LaunchHookContract.fragment)
        assertNoExtraHooks(LaunchHookContract.FRAGMENT_CLASS, LaunchHookContract.fragment)
    }

    @Test
    fun frameworkFragmentHooksArePublicStaticWithTheDocumentedDescriptors() {
        assertHooksExist(LaunchHookContract.frameworkFragment)
        assertNoExtraHooks(LaunchHookContract.FRAMEWORK_FRAGMENT_CLASS, LaunchHookContract.frameworkFragment)
    }

    @Test
    fun pendingIntentHooksArePublicStaticWithTheDocumentedDescriptors() {
        assertHooksExist(LaunchHookContract.pendingIntent)
        assertNoExtraHooks(LaunchHookContract.PENDING_INTENT_CLASS, LaunchHookContract.pendingIntent)
    }
}
