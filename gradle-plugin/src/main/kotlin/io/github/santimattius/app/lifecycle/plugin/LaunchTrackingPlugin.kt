package io.github.santimattius.app.lifecycle.plugin

import com.android.build.api.instrumentation.FramesComputationMode
import com.android.build.api.instrumentation.InstrumentationScope
import com.android.build.api.variant.ApplicationAndroidComponentsExtension
import com.android.build.api.variant.Variant
import io.github.santimattius.app.lifecycle.plugin.agp.LaunchTrackingClassVisitorFactory
import io.github.santimattius.app.lifecycle.plugin.rewrite.HookTable
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.attributes.Attribute

/**
 * Wires the launch-tracking bytecode rewrite into an Android application module. It only reacts to
 * `com.android.application`: the ALL scope is not allowed on library modules, so a library gets a
 * warning and nothing else. Apply it to the application module only, and give that module the
 * `:core` runtime as a dependency.
 */
class LaunchTrackingPlugin : Plugin<Project> {

    override fun apply(project: Project) {
        val extension = project.extensions.create(LaunchTrackingExtension.NAME, LaunchTrackingExtension::class.java)

        project.pluginManager.withPlugin("com.android.application") {
            val components = project.extensions.getByType(ApplicationAndroidComponentsExtension::class.java)
            components.onVariants { variant ->
                val instrument = shouldInstrumentVariant(
                    enabled = extension.enabled.get(),
                    includeReleaseVariants = extension.includeReleaseVariants.get(),
                    debuggable = variant.debuggable,
                )
                if (!instrument) {
                    project.logger.info("launch tracking: variant '${variant.name}' left untouched")
                    return@onVariants
                }
                validateExcludes(extension.excludes.get())
                val scope = if (extension.instrumentDependencies.get()) {
                    InstrumentationScope.ALL
                } else {
                    InstrumentationScope.PROJECT
                }
                registerHooksCheck(project, variant)
                variant.instrumentation.transformClassesWith(LaunchTrackingClassVisitorFactory::class.java, scope) { params ->
                    params.excludes.set(extension.excludes)
                    params.hookTableVersion.set(HookTable.default().fingerprint)
                }
                // The rewrite keeps the operand stack shape at every call site, so frames can be copied.
                variant.instrumentation.setAsmFramesComputationMode(FramesComputationMode.COPY_FRAMES)
            }
        }

        project.pluginManager.withPlugin("com.android.dynamic-feature") {
            project.logger.warn(
                "launch tracking: dynamic-feature module ${project.path} is not supported and is left untouched; " +
                    "apply the plugin to the base application module.",
            )
        }

        project.pluginManager.withPlugin("com.android.library") {
            project.logger.warn(
                "launch tracking: ignored on library module ${project.path}; apply " +
                    "io.github.santimattius.app.lifecycle.launch-tracking to the application module instead.",
            )
        }
    }

    /** Registers the fail-fast check and makes the class transform (and the assemble lifecycle) wait for it. */
    private fun registerHooksCheck(project: Project, variant: Variant) {
        val check = project.tasks.register(
            variant.computeTaskName("check", "LaunchTrackingHooks"),
            CheckLaunchHooksTask::class.java,
        ) { task ->
            task.description = "Fails when the runtime hooks of launch tracking are not on the classpath."
            task.runtimeClasspath.from(
                variant.runtimeConfiguration.incoming.artifactView {
                    it.isLenient = true
                    it.attributes.attribute(Attribute.of("artifactType", String::class.java), "android-classes-jar")
                }.files,
            )
            task.projectPath.set(project.path)
            task.marker.set(project.layout.buildDirectory.file("intermediates/launchTracking/${variant.name}/hooks-checked"))
        }
        val gated = setOf(
            variant.computeTaskName("transform", "ClassesWithAsm"),
            "assemble" + variant.name.replaceFirstChar { it.uppercase() },
        )
        // configureEach with a name test stays lazy: tasks are only configured when something realizes them.
        project.tasks.configureEach { if (it.name in gated) it.dependsOn(check) }
    }
}
