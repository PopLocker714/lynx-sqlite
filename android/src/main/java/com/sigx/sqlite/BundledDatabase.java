package com.sigx.sqlite;

import androidx.sqlite.SQLite;
import androidx.sqlite.SQLiteConnection;
import androidx.sqlite.SQLiteStatement;
import androidx.sqlite.driver.bundled.BundledSQLiteDriver;
import java.io.Closeable;
import java.io.File;

// Keep AndroidX's Kotlin 2.x metadata behind Java for Sparkling's Kotlin 1.8 compiler.
final class BundledDatabase implements Closeable {
    private final SQLiteConnection connection;

    private BundledDatabase(SQLiteConnection connection) {
        this.connection = connection;
    }

    static BundledDatabase open(File file) {
        BundledDatabase database = new BundledDatabase(
            new BundledSQLiteDriver().open(file.getAbsolutePath())
        );
        try {
            database.execute("PRAGMA busy_timeout = 5000");
            database.execute("PRAGMA journal_mode = WAL");
            return database;
        } catch (RuntimeException error) {
            try {
                database.close();
            } catch (RuntimeException closeError) {
                error.addSuppressed(closeError);
            }
            throw error;
        }
    }

    Statement prepare(String sql) {
        return new Statement(connection.prepare(sql));
    }

    void execute(String sql) {
        SQLite.execSQL(connection, sql);
    }

    long readLong(String sql) {
        try (Statement statement = prepare(sql)) {
            if (!statement.step()) {
                throw new IllegalStateException("Expected a SQLite scalar result");
            }
            return statement.getLong(0);
        }
    }

    @Override
    public void close() {
        connection.close();
    }

    static final class Statement implements Closeable {
        static final int INTEGER = SQLite.SQLITE_DATA_INTEGER;
        static final int FLOAT = SQLite.SQLITE_DATA_FLOAT;
        static final int TEXT = SQLite.SQLITE_DATA_TEXT;
        static final int NULL = SQLite.SQLITE_DATA_NULL;

        private final SQLiteStatement delegate;

        private Statement(SQLiteStatement delegate) {
            this.delegate = delegate;
        }

        void bindNull(int index) {
            delegate.bindNull(index);
        }

        void bindLong(int index, long value) {
            delegate.bindLong(index, value);
        }

        void bindDouble(int index, double value) {
            delegate.bindDouble(index, value);
        }

        void bindText(int index, String value) {
            delegate.bindText(index, value);
        }

        int getColumnCount() {
            return delegate.getColumnCount();
        }

        int getColumnType(int index) {
            return delegate.getColumnType(index);
        }

        String getColumnName(int index) {
            return delegate.getColumnName(index);
        }

        long getLong(int index) {
            return delegate.getLong(index);
        }

        double getDouble(int index) {
            return delegate.getDouble(index);
        }

        String getText(int index) {
            return delegate.getText(index);
        }

        boolean step() {
            return delegate.step();
        }

        @Override
        public void close() {
            delegate.close();
        }
    }
}
