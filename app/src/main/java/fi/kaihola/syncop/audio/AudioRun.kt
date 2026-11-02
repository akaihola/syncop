package fi.kaihola.syncop.audio

import java.util.concurrent.locks.LockSupport

enum class RunState { STARTING, RUNNING, STOPPING, STOPPED, ERROR }

data class RunStatus(val state: RunState, val error: String? = null)

/** One worker owns all streams. Stop only requests cancellation; cleanup stays on the worker. */
internal class AudioRun(private val onState: (RunStatus) -> Unit) {
    @Volatile var state = RunState.STOPPED
        private set
    private var worker: Thread? = null
    private var failure: Exception? = null
    val active get() = state == RunState.STARTING || state == RunState.RUNNING
    val busy get() = active || state == RunState.STOPPING

    @Synchronized fun start(body: () -> Unit) {
        if (busy) return
        failure = null
        report(RunState.STARTING)
        try {
            worker = Thread({
                try {
                    body()
                } catch (error: Exception) {
                    fail(error)
                } finally {
                    synchronized(this) {
                        worker = null
                        report(if (failure == null) RunState.STOPPED else RunState.ERROR)
                    }
                }
            }, "syncop-audio").also { it.start() }
        } catch (error: Exception) {
            failure = error
            worker = null
            report(RunState.STOPPING)
            report(RunState.ERROR)
        }
    }

    @Synchronized fun started() {
        if (state == RunState.STARTING) report(RunState.RUNNING)
    }

    @Synchronized fun stop() {
        if (!active) return
        report(RunState.STOPPING)
        worker?.let { LockSupport.unpark(it) }
    }

    @Synchronized fun fail(error: Exception) {
        if (failure == null) failure = error
    }

    /** A failed stop must not prevent release or cleanup of the other stream. */
    fun close(stop: () -> Unit, release: () -> Unit) {
        try { stop() } catch (error: Exception) { fail(error) }
        finally { try { release() } catch (error: Exception) { fail(error) } }
    }

    fun pause() { if (active) LockSupport.parkNanos(2_000_000) }

    private fun report(next: RunState) {
        state = next
        onState(RunStatus(next, failure?.message ?: failure?.javaClass?.simpleName))
    }
}

/** Zero is normal for nonblocking IO, but a dead stream must not run forever. */
internal class StreamProgress {
    private var last = System.nanoTime()
    fun update(count: Int, requested: Int, name: String) {
        check(count in 0..requested) { "$name failed ($count)" }
        val now = System.nanoTime()
        if (count > 0) last = now
        check(now - last < 2_000_000_000L) { "$name made no progress for 2 seconds" }
    }
}
