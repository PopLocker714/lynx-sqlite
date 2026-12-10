package com.sigx.sqlite

import android.content.Context
import com.lynx.jsbridge.LynxMethod
import com.lynx.jsbridge.LynxModule
import com.lynx.jsbridge.LynxNativeModule
import com.lynx.react.bridge.Callback
import com.lynx.react.bridge.JavaOnlyArray
import com.lynx.react.bridge.JavaOnlyMap
import com.lynx.react.bridge.ReadableArray
import com.lynx.react.bridge.ReadableMap
import com.lynx.react.bridge.ReadableType

/**
 * SQLite database module backed by AndroidX BundledSQLiteDriver.
 *
 * JS usage (via the `@lynx-lab/sqlite` wrapper):
 *
 *   NativeModules.Sqlite.open(name, options, cb)            -> { handle }
 *   NativeModules.Sqlite.execute(handle, sql, params, cb)   -> { rows, rowsAffected, insertId? }
 *   NativeModules.Sqlite.executeBatch(handle, stmts, cb)    -> { rowsAffected }
 *   NativeModules.Sqlite.beginTransaction/commit/rollback(handle, cb)
 *   NativeModules.Sqlite.close(handle, cb)
 *   NativeModules.Sqlite.deleteDatabase(name, cb)
 *
 * Every callback resolves with the result map on success or `{ error }` on
 * failure. All statement work runs on the handle's single-thread executor
 * (see [SqliteStore]) so the JS thread is never blocked and statements for
 * one database never interleave.
 */
@LynxNativeModule(name = "Sqlite")
class SqliteModule(context: Context) : LynxModule(context) {
    private val store = SqliteStore()

    @LynxMethod
    fun open(name: String?, @Suppress("UNUSED_PARAMETER") options: ReadableMap?, callback: Callback?) {
        val dbName = name?.takeIf { isPlainName(it) }
            ?: return err(callback, "Database name must be a plain file name")
        store.submitFileOperation {
            try {
                val file = mContext.getDatabasePath(dbName)
                file.parentFile?.mkdirs()
                val db = BundledDatabase.open(file)
                val handle = store.register(db)
                if (handle == null) {
                    db.close()
                } else {
                    reply(callback, JavaOnlyMap().apply { putInt("handle", handle) })
                }
            } catch (e: Exception) {
                err(callback, e.message ?: "Unable to open database")
            } catch (_: LinkageError) {
                err(callback, "Unable to load bundled SQLite")
            }
        }
    }

    @LynxMethod
    fun execute(handle: Int, sql: String?, params: ReadableArray?, callback: Callback?) {
        if (sql.isNullOrBlank()) return err(callback, "SQL is required")
        submit(handle, callback) { db -> runStatement(db, sql, params) }
    }

    @LynxMethod
    fun queryRows(handle: Int, sql: String?, params: ReadableArray?, callback: Callback?) {
        if (sql.isNullOrBlank()) return err(callback, "SQL is required")
        submit(handle, callback) { db ->
            db.prepare(sql).use { statement ->
                if (params != null) bindParams(statement, params)
                query(statement)
            }
        }
    }

    @LynxMethod
    fun executeBatch(handle: Int, statements: ReadableArray?, callback: Callback?) {
        submit(handle, callback) { db ->
            if (statements == null || statements.size() == 0) {
                return@submit JavaOnlyMap().apply { putInt("rowsAffected", 0) }
            }
            db.execute("BEGIN IMMEDIATE")
            var total = 0.0
            try {
                for (i in 0 until statements.size()) {
                    val stmt = statements.getMap(i)
                        ?: throw IllegalArgumentException("Statement $i is not an object")
                    val sql = stmt.getString("sql")
                    if (sql.isNullOrBlank()) throw IllegalArgumentException("Statement $i has no sql")
                    val result = runStatement(db, sql, stmt.getArray("params"))
                    total += result.getDouble("rowsAffected")
                }
                db.execute("COMMIT")
            } catch (error: Exception) {
                try {
                    db.execute("ROLLBACK")
                } catch (rollbackError: Exception) {
                    error.addSuppressed(rollbackError)
                }
                throw error
            }
            JavaOnlyMap().apply { putDouble("rowsAffected", total) }
        }
    }

    @LynxMethod
    fun beginTransaction(handle: Int, callback: Callback?) {
        transactionCommand(handle, "BEGIN IMMEDIATE", callback)
    }

    @LynxMethod
    fun commit(handle: Int, callback: Callback?) {
        transactionCommand(handle, "COMMIT", callback)
    }

    @LynxMethod
    fun rollback(handle: Int, callback: Callback?) {
        transactionCommand(handle, "ROLLBACK", callback)
    }

    private fun transactionCommand(handle: Int, sql: String, callback: Callback?) {
        submit(handle, callback) { db ->
            db.execute(sql)
            JavaOnlyMap()
        }
    }

    private fun submit(handle: Int, callback: Callback?, action: (BundledDatabase) -> JavaOnlyMap) {
        val entry = store.get(handle)
            ?: return err(callback, "No open database for handle $handle")
        val accepted = entry.submit operation@{
            val result = try {
                action(entry.db)
            } catch (error: Exception) {
                err(callback, error.message ?: "SQLite operation failed")
                return@operation
            }
            reply(callback, result)
        }
        if (!accepted) err(callback, "No open database for handle $handle")
    }

    @LynxMethod
    fun close(handle: Int, callback: Callback?) {
        val entry = store.remove(handle)
            ?: return err(callback, "No open database for handle $handle")
        closeEntry(entry, callback)
    }

    override fun destroy() {
        store.destroy().forEach { closeEntry(it, null) }
        super.destroy()
    }

    private fun closeEntry(entry: SqliteStore.Entry, callback: Callback?) {
        entry.close {
            try {
                entry.db.close()
                reply(callback, JavaOnlyMap())
            } catch (e: Exception) {
                err(callback, e.message ?: "close failed")
            }
        }
    }

    @LynxMethod
    fun deleteDatabase(name: String?, callback: Callback?) {
        val dbName = name?.takeIf { isPlainName(it) }
            ?: return err(callback, "Database name must be a plain file name")
        store.submitFileOperation {
            try {
                // Also removes the -wal/-shm sidecars.
                mContext.deleteDatabase(dbName)
                reply(callback, JavaOnlyMap())
            } catch (e: Exception) {
                err(callback, e.message ?: "deleteDatabase failed")
            }
        }
    }

    // ── statement execution ────────────────────────────────────────────────

    private fun runStatement(db: BundledDatabase, sql: String, params: ReadableArray?): JavaOnlyMap {
        db.prepare(sql).use { statement ->
            if (params != null) bindParams(statement, params)
            if (statement.columnCount > 0) return query(statement)
            statement.step()
        }

        val result = JavaOnlyMap().apply { putArray("rows", JavaOnlyArray()) }
        when (firstKeyword(sql)) {
            "INSERT", "REPLACE" -> {
                val inserted = db.readLong("SELECT changes()") > 0
                result.putInt("rowsAffected", if (inserted) 1 else 0)
                if (inserted) {
                    result.putDouble("insertId", db.readLong("SELECT last_insert_rowid()").toDouble())
                }
            }
            "UPDATE", "DELETE", "WITH" -> {
                result.putDouble("rowsAffected", db.readLong("SELECT changes()").toDouble())
            }
            else -> result.putInt("rowsAffected", 0)
        }
        return result
    }

    private fun query(statement: BundledDatabase.Statement): JavaOnlyMap {
        val rows = JavaOnlyArray()
        val columns = List(statement.columnCount) { statement.getColumnName(it) }
        while (statement.step()) {
            val row = JavaOnlyMap()
            for ((index, column) in columns.withIndex()) {
                when (statement.getColumnType(index)) {
                    BundledDatabase.Statement.NULL -> row.putNull(column)
                    BundledDatabase.Statement.INTEGER ->
                        row.putDouble(column, statement.getLong(index).toDouble())
                    BundledDatabase.Statement.FLOAT -> row.putDouble(column, statement.getDouble(index))
                    BundledDatabase.Statement.TEXT -> row.putString(column, statement.getText(index))
                    else -> throw IllegalArgumentException(
                        "BLOB columns are not supported (column \"$column\") — " +
                            "store a file path or base64 TEXT instead",
                    )
                }
            }
            rows.pushMap(row)
        }
        return JavaOnlyMap().apply {
            putArray("rows", rows)
            putInt("rowsAffected", 0)
        }
    }

    /** Typed 1-based binds. The JS side pre-coerces params to string | number | null. */
    private fun bindParams(statement: BundledDatabase.Statement, params: ReadableArray) {
        for (i in 0 until params.size()) {
            val index = i + 1
            when (params.getType(i)) {
                ReadableType.Null -> statement.bindNull(index)
                ReadableType.String -> statement.bindText(index, params.getString(i))
                ReadableType.Number -> {
                    val d = params.getDouble(i)
                    // Integral doubles bind as INTEGER so id comparisons are exact.
                    if (d == Math.floor(d) && !d.isInfinite() && Math.abs(d) <= MAX_SAFE_INTEGER) {
                        statement.bindLong(index, d.toLong())
                    } else {
                        statement.bindDouble(index, d)
                    }
                }
                else -> throw IllegalArgumentException(
                    "Unsupported parameter type at index $index — bind string, number or null",
                )
            }
        }
    }

    private fun firstKeyword(sql: String): String {
        val m = HEAD_KEYWORD.find(sql)
        return m?.groupValues?.get(1)?.uppercase() ?: ""
    }

    private fun err(callback: Callback?, message: String) {
        reply(callback, JavaOnlyMap().apply { putString("error", message) })
    }

    private fun reply(callback: Callback?, result: JavaOnlyMap) {
        if (callback != null) store.deliver { callback.invoke(result) }
    }

    /**
     * The name becomes a filesystem path — restrict it to a plain file name
     * so a caller bypassing the JS wrapper can't traverse out of the app's
     * database directory. Mirrors the JS-side validation.
     */
    private fun isPlainName(name: String): Boolean =
        name != "." && name != ".." && PLAIN_NAME.matches(name)

    private companion object {
        val PLAIN_NAME = Regex("^[A-Za-z0-9._-]+$")
        val HEAD_KEYWORD = Regex("^[\\s(]*([A-Za-z]+)")
        const val MAX_SAFE_INTEGER = 9007199254740992.0 // 2^53
    }
}
