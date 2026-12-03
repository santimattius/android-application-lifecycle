package io.github.santimattius.app.lifecycle.plugin.agp

import com.android.build.api.instrumentation.AsmClassVisitorFactory
import com.android.build.api.instrumentation.ClassContext
import com.android.build.api.instrumentation.ClassData
import io.github.santimattius.app.lifecycle.plugin.rewrite.HookTable
import io.github.santimattius.app.lifecycle.plugin.rewrite.InstrumentationFilter
import io.github.santimattius.app.lifecycle.plugin.rewrite.LaunchRewriter
import org.gradle.api.logging.Logging
import org.objectweb.asm.ClassVisitor

/**
 * Memo of the filter per parameters object. The factory itself cannot hold it: Gradle only
 * instantiates an abstract class as a managed type when it declares no fields, and otherwise tries
 * (and fails) to Java-serialize the injected properties. Keys compare by identity and are weak, so
 * entries vanish with the build; values are immutable and derived only from the key, so a racing
 * recomputation is harmless.
 */
internal object FilterMemo {
    private val filters = java.util.Collections.synchronizedMap(java.util.WeakHashMap<LaunchTrackingParameters, InstrumentationFilter>())

    fun filterFor(parameters: LaunchTrackingParameters): InstrumentationFilter =
        filters[parameters] ?: InstrumentationFilter(parameters.excludes.get()).also { filters[parameters] = it }
}

/** Per parameters object (so per variant and build): the warn-once reporter, same weak identity scheme. */
internal object ReporterMemo {
    private val reporters = java.util.Collections.synchronizedMap(java.util.WeakHashMap<LaunchTrackingParameters, UnresolvedReceiverReporter>())
    private val logger = Logging.getLogger(LaunchTrackingClassVisitorFactory::class.java)

    fun reporterFor(parameters: LaunchTrackingParameters): UnresolvedReceiverReporter = synchronized(reporters) {
        reporters.getOrPut(parameters) { UnresolvedReceiverReporter { logger.warn(it) } }
    }
}

/** AGP entry point. Fieldless on purpose, see [FilterMemo]. */
abstract class LaunchTrackingClassVisitorFactory : AsmClassVisitorFactory<LaunchTrackingParameters> {

    override fun isInstrumentable(classData: ClassData): Boolean = FilterMemo.filterFor(parameters.get()).shouldInstrument(classData.className)

    override fun createClassVisitor(classContext: ClassContext, nextClassVisitor: ClassVisitor): ClassVisitor {
        return LaunchRewriter(
            next = nextClassVisitor,
            table = HookTable.default(),
            resolver = ClassDataHierarchyResolver(classContext::loadClassData),
            diagnostics = ReporterMemo.reporterFor(parameters.get()),
        )
    }
}
