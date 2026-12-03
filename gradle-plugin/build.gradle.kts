plugins {
    alias(libs.plugins.kotlinJvm)
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    // AGP 9.5.3 pins ASM 9.9. At runtime the plugin gets ASM from the AGP/Gradle classpath, so the
    // engine only needs it to compile; tests need it on their own runtime classpath.
    compileOnly(libs.asm)

    testImplementation(libs.asm)
    testImplementation(libs.asm.util)
    testImplementation(libs.asm.commons)
    testImplementation(libs.junit)
}

tasks.test {
    // Rewritten fixtures are loaded by a custom class loader ("remote" classes); force the verifier
    // on for every class regardless of the JDK default.
    jvmArgs("-Xverify:all")
}
