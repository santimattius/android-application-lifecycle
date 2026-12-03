package io.github.santimattius.app.lifecycle.plugin.agp

import io.github.santimattius.app.lifecycle.plugin.rewrite.UnresolvedCall
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class UnresolvedReceiverReporterTest {

    private fun call(owner: String) = UnresolvedCall("com.app.Caller", "go", owner, "startActivity", "(Landroid/content/Intent;)V")

    @Test
    fun reportsEachDistinctOwnerOnce() {
        val warnings = mutableListOf<String>()
        val reporter = UnresolvedReceiverReporter { warnings += it }
        repeat(3) { reporter.unresolvedReceiver(call("com/lib/A")) }
        reporter.unresolvedReceiver(call("com/lib/B"))
        assertEquals(2, warnings.size)
        assertTrue(warnings[0], "com/lib/A" in warnings[0] && "left untouched" in warnings[0])
    }

    @Test
    fun capsTheNumberOfReportedOwners() {
        val warnings = mutableListOf<String>()
        val reporter = UnresolvedReceiverReporter(limit = 20) { warnings += it }
        repeat(50) { reporter.unresolvedReceiver(call("com/lib/C$it")) }
        assertEquals(20, warnings.size)
    }

    @Test
    fun isThreadSafe() {
        val warnings = CopyOnWriteArrayList<String>()
        val reporter = UnresolvedReceiverReporter(limit = 20) { warnings += it }
        val pool = Executors.newFixedThreadPool(8)
        repeat(8) { pool.execute { repeat(200) { i -> reporter.unresolvedReceiver(call("com/lib/D${i % 30}")) } } }
        pool.shutdown()
        assertTrue(pool.awaitTermination(10, TimeUnit.SECONDS))
        assertEquals(20, warnings.size)
        assertEquals(20, warnings.toSet().size)
    }
}
