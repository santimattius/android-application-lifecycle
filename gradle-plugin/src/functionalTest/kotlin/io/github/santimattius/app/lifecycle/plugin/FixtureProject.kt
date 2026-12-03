package io.github.santimattius.app.lifecycle.plugin

import org.gradle.testkit.runner.BuildResult
import org.gradle.testkit.runner.GradleRunner
import org.objectweb.asm.ClassReader
import org.objectweb.asm.ClassVisitor
import org.objectweb.asm.MethodVisitor
import org.objectweb.asm.Opcodes
import java.io.File
import java.util.Properties

/** One copy of the fixture build in a temporary directory, built repeatedly with different arguments. */
class FixtureProject(val dir: File) {

    init {
        File(System.getProperty("fixture.dir")).copyRecursively(dir, overwrite = true)
        File(dir, "local.properties").writeText("sdk.dir=${sdkDir().replace("\\", "\\\\")}\n")
    }

    private fun runner(vararg args: String) = GradleRunner.create()
        .withProjectDir(dir)
        .withPluginClasspath()
        // The real Gradle user home keeps the dependency cache warm; a fresh TestKit home would
        // re-download AGP and its dependencies.
        .withTestKitDir(realGradleUserHome())
        .withArguments(*args, "--stacktrace")
        .forwardOutput()

    fun build(vararg args: String): BuildResult = runner(*args).build()

    fun buildAndFail(vararg args: String): BuildResult = runner(*args).buildAndFail()

    /** Every `*.class` file named [simpleName] under the app's build directory, as paths relative to it. */
    fun classFiles(simpleName: String): List<File> =
        File(dir, "app/build").walkTopDown().filter { it.isFile && it.name == "$simpleName.class" }.toList()

    private fun sdkDir(): String {
        System.getenv("ANDROID_HOME")?.takeIf { it.isNotBlank() }?.let { return it }
        System.getenv("ANDROID_SDK_ROOT")?.takeIf { it.isNotBlank() }?.let { return it }
        val local = File(System.getProperty("repo.root"), "local.properties")
        if (local.isFile) {
            Properties().apply { local.inputStream().use(::load) }.getProperty("sdk.dir")?.let { return it }
        }
        error("Android SDK not found: set ANDROID_HOME or sdk.dir in local.properties")
    }

    private fun realGradleUserHome(): File =
        System.getenv("GRADLE_USER_HOME")?.takeIf { it.isNotBlank() }?.let(::File)
            ?: File(System.getProperty("user.home"), ".gradle")
}

/** What a class file's methods call, read with ASM: `owner.name(descriptor)` per opcode. */
data class Call(val opcode: Int, val owner: String, val name: String, val descriptor: String)

fun callsIn(classFile: File): List<Call> {
    val calls = mutableListOf<Call>()
    ClassReader(classFile.readBytes()).accept(
        object : ClassVisitor(Opcodes.ASM9) {
            override fun visitMethod(a: Int, n: String, d: String, s: String?, e: Array<out String>?) =
                object : MethodVisitor(Opcodes.ASM9) {
                    override fun visitMethodInsn(op: Int, owner: String, name: String, desc: String, itf: Boolean) {
                        calls += Call(op, owner, name, desc)
                    }
                }
        },
        0,
    )
    return calls
}

const val HOOKS = "io/github/santimattius/app/lifecycle/core/LaunchHooks"

fun Call.isHookCall() = opcode == Opcodes.INVOKESTATIC && owner == HOOKS && name == "startActivity"
fun Call.isOriginalStartActivity() = opcode == Opcodes.INVOKEVIRTUAL && name == "startActivity"
