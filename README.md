# @lynx-lab/sqlite

[Русский](README.ru.md)

Local SQLite for Lynx apps. This development candidate uses the system SQLite
on Android and iOS. SQL and migrations belong to the app.

| Platform | Sparkling integration |
|---|---|
| Android | Lynx `lynx.lib.json` and generated native module registration |
| iOS | Lynx CocoaPods plugin installs the Pod. Register the Swift module on each Lynx view config |
| Web | — |

Install the provided development archive with `bun add ./lynx-lab-sqlite-0.0.0-development.1.tgz`
and rebuild the native app. On iOS run `bundle exec pod install` from the host's
`ios` folder, import `LynxSQLite` in the host, and call
`LynxSQLite.register(in: config)` before building the Lynx view.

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
`close()` when the owner finishes using the database. Closing a Lynx view
alone does not close an open database.

The Android and iOS drivers are adapted from
[@sigx/lynx-sqlite 0.35.0](https://registry.npmjs.org/@sigx/lynx-sqlite/-/lynx-sqlite-0.35.0.tgz)
under MIT. The archive SHA-256 is
`dc643bf2a19b04365e50bb257b5b2af215716de1e9161d931fc7b9d68bb1607f`.
The original license is included.
