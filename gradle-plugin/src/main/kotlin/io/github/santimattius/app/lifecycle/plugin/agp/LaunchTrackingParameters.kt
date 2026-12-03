package io.github.santimattius.app.lifecycle.plugin.agp

import com.android.build.api.instrumentation.InstrumentationParameters
import org.gradle.api.provider.Property
import org.gradle.api.provider.SetProperty
import org.gradle.api.tasks.Input

/** Inputs of the instrumentation: any change invalidates the cached transformed classes. */
interface LaunchTrackingParameters : InstrumentationParameters {

    /** User supplied package prefixes that are never rewritten. */
    @get:Input
    val excludes: SetProperty<String>

    /** Fingerprint of the rewrite table, so editing the table invalidates build-cache entries. */
    @get:Input
    val hookTableVersion: Property<String>
}
