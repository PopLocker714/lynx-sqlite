export type SqlValue = string | number | null
export type SqlRow = Readonly<Record<string, SqlValue | undefined>>
export type SqlStatement = { sql: string; params?: readonly SqlValue[] }

export interface SQLiteDatabase {
    /** Read rows from a single SQL query. */
    query(sql: string, params?: readonly SqlValue[]): Promise<readonly SqlRow[]>
    /** Apply SQL statements as one transaction, rolling back a failed batch. */
    executeBatch(statements: readonly SqlStatement[]): Promise<void>
    /** Close this handle. Callers must acquire a new handle after closing. */
    close(): Promise<void>
}

type Reply = (value: unknown) => void

interface SqliteNativeModule {
    open(name: string, options: object, reply: Reply): void
    queryRows(handle: number, sql: string, params: readonly SqlValue[], reply: Reply): void
    executeBatch(
        handle: number,
        statements: readonly { sql: string; params: readonly SqlValue[] }[],
        reply: Reply,
    ): void
    close(handle: number, reply: Reply): void
}

declare const NativeModules: { Sqlite?: SqliteNativeModule }

function isRecord(value: unknown): value is Record<string, unknown> {
    return typeof value === 'object' && value !== null && !Array.isArray(value)
}

function isSqlValue(value: unknown): value is SqlValue {
    return (
        value === null ||
        (typeof value === 'number' && Number.isFinite(value)) ||
        (typeof value === 'string' && !value.includes('\0'))
    )
}

function isRow(value: unknown): value is SqlRow {
    return isRecord(value) && Object.values(value).every(isSqlValue)
}

// Skip SQLite comments and separators before checking the first statement keyword.
const statementStart = /^(?:[\s;]|--[^\r\n]*(?:\r?\n|$)|\/\*[\s\S]*?\*\/)*([a-z]+)/i
const controlStatements = new Set(['BEGIN', 'COMMIT', 'END', 'ROLLBACK', 'SAVEPOINT', 'RELEASE'])

function validateStatement(sql: string, params: readonly SqlValue[]) {
    if (typeof sql !== 'string' || !sql.trim() || sql.includes('\0')) {
        throw new TypeError('Expected a non-empty SQL statement')
    }
    if (!Array.isArray(params) || !Array.from(params).every(isSqlValue)) {
        throw new TypeError('Bind parameters must be finite numbers, text without NUL, or null')
    }
    const keyword = statementStart.exec(sql)?.[1]?.toUpperCase()
    if (keyword && controlStatements.has(keyword)) {
        throw new TypeError('Use executeBatch to manage SQLite transactions')
    }
}

function invoke(
    operation: keyof SqliteNativeModule,
    start: (reply: Reply) => void,
): Promise<Record<string, unknown>> {
    return new Promise((resolve, reject) => {
        start((result) => {
            if (!isRecord(result) || ('error' in result && typeof result.error !== 'string')) {
                reject(new Error(`SQLite ${operation} returned an invalid response`))
            } else if (typeof result.error === 'string') {
                reject(new Error(`SQLite ${operation}: ${result.error}`))
            } else {
                resolve(result)
            }
        })
    })
}

export async function openDatabase(name: string): Promise<SQLiteDatabase> {
    'background only'
    if (typeof name !== 'string' || !/^[A-Za-z0-9][A-Za-z0-9._-]{0,127}$/.test(name)) {
        throw new TypeError('Expected a plain SQLite file name')
    }
    const bridge = typeof NativeModules === 'undefined' ? undefined : NativeModules.Sqlite
    if (!bridge) throw new Error('The Lynx SQLite native module is not registered')

    const { handle } = await invoke('open', (reply) => bridge.open(name, {}, reply))
    if (typeof handle !== 'number' || !Number.isSafeInteger(handle) || handle < 1) {
        throw new Error('SQLite open returned an invalid handle')
    }

    let closing: Promise<void> | undefined
    function ensureOpen() {
        if (closing) throw new Error('The SQLite database is closed')
    }

    return {
        async query(sql, params = []) {
            ensureOpen()
            validateStatement(sql, params)
            const { rows } = await invoke('queryRows', (reply) =>
                bridge.queryRows(handle, sql, params, reply),
            )
            if (!Array.isArray(rows) || !rows.every(isRow)) {
                throw new Error('SQLite query returned invalid rows')
            }
            return rows
        },
        async executeBatch(statements) {
            ensureOpen()
            const batch = statements.map(({ sql, params = [] }) => {
                validateStatement(sql, params)
                return { sql, params }
            })
            await invoke('executeBatch', (reply) => bridge.executeBatch(handle, batch, reply))
        },
        close() {
            closing ??= invoke('close', (reply) => bridge.close(handle, reply)).then(
                () => undefined,
            )
            return closing
        },
    }
}
