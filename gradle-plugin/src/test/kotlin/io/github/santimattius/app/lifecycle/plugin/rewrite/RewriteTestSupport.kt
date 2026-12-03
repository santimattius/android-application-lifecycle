package io.github.santimattius.app.lifecycle.plugin.rewrite

import java.io.PrintWriter
import java.io.StringWriter
import org.objectweb.asm.ClassReader
import org.objectweb.asm.ClassVisitor
import org.objectweb.asm.ClassWriter
import org.objectweb.asm.MethodVisitor
import org.objectweb.asm.Opcodes
import org.objectweb.asm.util.CheckClassAdapter

/** Resolves hierarchies by reading the test classpath with ASM; [unknown] owners resolve to null. */
class ClasspathResolver(
    private val unknown: Set<String> = emptySet(),
    private val extra: Map<String, ByteArray> = emptyMap(),
) : HierarchyResolver {
    override fun isSubtypeOf(owner: String, ancestor: String): Boolean? {
        if (owner in unknown) return null
        val pending = ArrayDeque(listOf(owner))
        val seen = HashSet<String>()
        while (pending.isNotEmpty()) {
            val current = pending.removeFirst()
            if (current == ancestor) return true
            if (!seen.add(current) || current == "java/lang/Object") continue
            val bytes = extra[current] ?: classBytes(current) ?: return null
            val reader = ClassReader(bytes)
            reader.superName?.let(pending::add)
            reader.interfaces.forEach(pending::add)
        }
        return false
    }
}

fun classBytes(internalName: String): ByteArray? =
    ClasspathResolver::class.java.classLoader.getResourceAsStream("$internalName.class")?.use { it.readBytes() }

/** Runs [LaunchRewriter] over [bytes]; frames are copied, nothing is recomputed. */
fun rewrite(
    bytes: ByteArray,
    resolver: HierarchyResolver = ClasspathResolver(),
    diagnostics: RewriteDiagnostics = RewriteDiagnostics { },
    table: HookTable = HookTable.default(),
    readerFlags: Int = 0,
): ByteArray {
    val writer = ClassWriter(0)
    ClassReader(bytes).accept(LaunchRewriter(writer, table, resolver, diagnostics), readerFlags)
    return writer.toByteArray()
}

/** The same pipeline without the rewriter. */
fun plainCopy(bytes: ByteArray): ByteArray {
    val writer = ClassWriter(0)
    ClassReader(bytes).accept(writer, 0)
    return writer.toByteArray()
}

fun maxStacks(bytes: ByteArray): Map<String, Int> {
    val result = LinkedHashMap<String, Int>()
    ClassReader(bytes).accept(object : ClassVisitor(Opcodes.ASM9) {
        override fun visitMethod(a: Int, name: String, d: String, s: String?, e: Array<out String>?): MethodVisitor {
            val key = name + d
            return object : MethodVisitor(Opcodes.ASM9) {
                override fun visitMaxs(maxStack: Int, maxLocals: Int) {
                    result[key] = maxStack
                }
            }
        }
    }, 0)
    return result
}

/** Loads the given classes from [bytes] itself and everything else from the parent loader. */
class FixtureLoader(private val bytes: Map<String, ByteArray>) : ClassLoader(FixtureLoader::class.java.classLoader) {
    override fun loadClass(name: String, resolve: Boolean): Class<*> {
        val data = bytes[name] ?: return super.loadClass(name, resolve)
        synchronized(getClassLoadingLock(name)) {
            return findLoadedClass(name) ?: defineClass(name, data, 0, data.size)
        }
    }
}

/** Data flow verification of [bytes] with asm-util; returns the verifier output (empty when valid). */
fun staticVerify(bytes: ByteArray, loader: ClassLoader): String {
    val out = StringWriter()
    CheckClassAdapter.verify(ClassReader(bytes), loader, false, PrintWriter(out))
    return out.toString()
}
