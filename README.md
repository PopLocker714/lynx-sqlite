# @lynx-lab/sqlite

[Русский](README.ru.md)

Local SQLite for Lynx apps. Android includes SQLite with FTS5 through AndroidX
SQLite Bundled. iOS uses the system SQLite. SQL and migrations belong to the app.

| Platform | Sparkling integration |
|---|---|
| Android | Lynx `lynx.lib.json` and generated native module registration |
| iOS | Lynx CocoaPods plugin installs the Pod. Register the Swift module on each Lynx view config |
| Web | — |

Install the provided release candidate with `bun add ./lynx-lab-sqlite-0.1.0-rc.1.tgz`
and rebuild the native app. On iOS run `bundle exec pod install` from the host's
`ios` folder, import `LynxSQLite` in the host, and call
`LynxSQLite.register(in: config)` before building the Lynx view.

Android needs D8/R8 with Kotlin 2.x metadata support. Sparkling's bundled
D8 4.0.52 (AGP 7.4.2) fails to compile the AndroidX dependency.
Use portable SQLite collations such as `BINARY` or `NOCASE` in schemas shared
with earlier versions. Android framework collations such as `LOCALIZED` are
unavailable in the bundled engine.

```ts
import { openDatabase } from '@lynx-lab/sqlite'

const database = await openDatabase('reading.db')
try {
    await database.executeBatch([
        { sql: 'CREATE TABLE IF NOT EXISTS progress (id TEXT PRIMARY KEY, verse INTEGER)' },
        { sql: 'INSERT OR REPLACE INTO progress VALUES (?, ?)', params: ['chapter-1', 4] },
    ])
    const progress = await database.query('SELECT verse FROM progress WHERE id = ?', ['chapter-1'])
    console.log(progress)
} finally {
    await database.close()
}
```

Call the API from the Lynx background thread. Use one SQL statement per
entry and bound parameters for values. A batch manages its own transaction.
Serialize schema upgrades in your app before handing out the database.
Parameters and result cells support text, finite numbers and null. Use
JavaScript safe integers where integer precision is required. The driver
creates local database files in the application sandbox.
Use app-owned read SQL with `query` and limit the size of result sets. Call
`close()` when the owner finishes using the database. Opening runs on a native
worker. When Lynx destroys the owning native module, queued SQL finishes before
its connection closes. Queued opens are skipped, and an open already in progress
closes its connection when it completes. Teardown drops pending callbacks.
Open a new connection to use the same file from a new runtime.

The Android and iOS drivers are adapted from
[@sigx/lynx-sqlite 0.35.0](https://registry.npmjs.org/@sigx/lynx-sqlite/-/lynx-sqlite-0.35.0.tgz)
under MIT. The archive SHA-256 is
`dc643bf2a19b04365e50bb257b5b2af215716de1e9161d931fc7b9d68bb1607f`.
The original license is included.
