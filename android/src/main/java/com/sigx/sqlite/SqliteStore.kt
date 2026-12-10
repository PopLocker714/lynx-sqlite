package com.sigx.sqlite

import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * The native module owns its connections. Each connection executes statements
 * on one queue, including the final close after accepted work finishes.
 */
internal class SqliteStore {

    class Entry(val db: BundledDatabase, private val executor: ExecutorService) {
        private var closed = false

        @Synchronized
        fun submit(action: () -> Unit): Boolean {
            if (closed) return false
            executor.execute(action)
            return true
        }

        @Synchronized
        fun close(action: () -> Unit) {
            closed = true
            executor.execute(action)
            executor.shutdown()
        }
    }

    private val entries = mutableMapOf<Int, Entry>()
    private val fileOperations = Executors.newSingleThreadExecutor { task ->
        Thread(task, "lynx-sqlite-files")
    }
    private var destroyed = false

    @Synchronized
    fun submitFileOperation(action: () -> Unit) {
        if (!destroyed) {
            fileOperations.execute {
                if (isActive()) action()
            }
        }
    }

    @Synchronized
    private fun isActive() = !destroyed

    @Synchronized
    fun register(db: BundledDatabase): Int? {
        if (destroyed) return null
        val handle = nextHandle.getAndIncrement()
        entries[handle] = Entry(
            db,
            Executors.newSingleThreadExecutor { r -> Thread(r, "sigx-sqlite-$handle") },
        )
        return handle
    }

    @Synchronized
    fun get(handle: Int): Entry? = entries[handle]

    @Synchronized
    fun remove(handle: Int): Entry? = entries.remove(handle)

    @Synchronized
    fun deliver(action: () -> Unit) {
        if (!destroyed) action()
    }

    @Synchronized
    fun destroy(): List<Entry> {
        if (destroyed) return emptyList()
        destroyed = true
        fileOperations.shutdown()
        return entries.values.toList().also { entries.clear() }
    }

    private companion object {
        val nextHandle = AtomicInteger(1)
    }
}
