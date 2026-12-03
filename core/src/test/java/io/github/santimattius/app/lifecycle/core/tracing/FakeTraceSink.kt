package io.github.santimattius.app.lifecycle.core.tracing

/**
 * Records what the planner does and checks that sections stay balanced: ending something that is
 * not open fails immediately.
 */
internal class FakeTraceSink(var enabled: Boolean = true) : TraceSink {

    val log = mutableListOf<String>()
    private val openAsync = linkedSetOf<Pair<String, Int>>()
    private val cookiesEverUsed = mutableSetOf<Int>()
    var syncDepth = 0
        private set
    var enabledReads = 0
        private set

    override val isEnabled: Boolean
        get() {
            enabledReads++
            return enabled
        }

    val openAsyncNames: List<String> get() = openAsync.map { it.first }

    /** Everything but the enabled check was silent. */
    val untouched: Boolean get() = log.isEmpty()

    override fun beginSection(name: String) {
        syncDepth++
        log += "B $name"
    }

    override fun endSection() {
        check(syncDepth > 0) { "endSection without begin. Log: $log" }
        syncDepth--
        log += "E"
    }

    override fun beginAsync(name: String, cookie: Int) {
        check(cookiesEverUsed.add(cookie)) { "cookie $cookie reused. Log: $log" }
        check(name.length <= 127) { "name too long: $name" }
        openAsync += name to cookie
        log += "S $name"
    }

    override fun endAsync(name: String, cookie: Int) {
        check(openAsync.remove(name to cookie)) { "endAsync of unknown $name/$cookie. Log: $log" }
        log += "F $name"
    }

    override fun counter(name: String, value: Long) {
        log += "C $name=$value"
    }
}
