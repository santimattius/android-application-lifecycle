package io.github.santimattius.app.lifecycle.core

import android.os.Debug
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.concurrent.TimeUnit

/** Percentiles of a set of nanosecond samples. */
class Stats(samples: LongArray, count: Int = samples.size) {
    private val sorted = samples.copyOf(count).also { it.sort() }
    val n = count
    val p50 get() = at(0.50)
    val p95 get() = at(0.95)
    val p99 get() = at(0.99)
    val max get() = if (n == 0) 0L else sorted[n - 1]

    private fun at(q: Double) = if (n == 0) 0L else sorted[minOf(n - 1, (q * n).toInt())]

    override fun toString() = "n=$n p50=${p50}ns p95=${p95}ns p99=${p99}ns max=${max}ns"
}

/** Allocation of the calling thread per call, from the ART thread counters. */
class Allocation(val objects: Double, val bytes: Double) {
    override fun toString() = "alloc=%.2f objs, %.1f B per call".format(objects, bytes)
}

/** Collects result lines, logs them and writes them to a file that can be pulled with adb. */
class BenchReport(private val fileName: String) {

    private val lines = ArrayList<String>()

    fun line(text: String) {
        lines.add(text)
        Log.i(TAG, text)
    }

    fun write() {
        val dir = InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null)
            ?: InstrumentationRegistry.getInstrumentation().targetContext.cacheDir
        File(dir, fileName).writeText(lines.joinToString("\n", postfix = "\n"))
        Log.i(TAG, "report written to ${File(dir, fileName).absolutePath}")
    }

    companion object {
        const val TAG = "MainThreadCost"
    }
}

object Bench {

    /** `-e runBenchmarks true` enables the benchmarks. */
    val enabled: Boolean
        get() = InstrumentationRegistry.getArguments().getString("runBenchmarks") == "true"

    /** Runs [block] on the main thread and waits for it. */
    fun onMain(block: () -> Unit) = InstrumentationRegistry.getInstrumentation().runOnMainSync(block)

    /** Cost of two back to back `System.nanoTime` calls, the floor of every sample. */
    fun nanoTimeFloor(iterations: Int = 20_000): Stats {
        val samples = LongArray(iterations)
        repeat(iterations) {
            val t0 = System.nanoTime()
            samples[it] = System.nanoTime() - t0
        }
        return Stats(samples)
    }

    /** Average allocation of the calling thread over [iterations] calls of [block]. */
    inline fun allocation(iterations: Int, block: () -> Unit): Allocation {
        @Suppress("DEPRECATION")
        run {
            Debug.startAllocCounting()
            Debug.resetThreadAllocCount()
            Debug.resetThreadAllocSize()
        }
        repeat(iterations) { block() }
        @Suppress("DEPRECATION")
        val objects = Debug.getThreadAllocCount()
        @Suppress("DEPRECATION")
        val bytes = Debug.getThreadAllocSize()
        @Suppress("DEPRECATION")
        Debug.stopAllocCounting()
        return Allocation(objects.toDouble() / iterations, bytes.toDouble() / iterations)
    }

    fun millis(nanos: Long) = TimeUnit.NANOSECONDS.toMillis(nanos)
}
