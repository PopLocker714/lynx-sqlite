# @lynx-lab/sqlite

[English](README.md)

Локальная SQLite для Lynx. На Android пакет включает SQLite с FTS5 через
AndroidX SQLite Bundled. На iOS используется системная SQLite.
Приложение владеет схемой и миграциями.

| Платформа | Подключение в Sparkling |
|---|---|
| Android | `lynx.lib.json` и сгенерированная регистрация нативного модуля |
| iOS | Плагин Lynx ставит Pod. Swift-модуль регистрируется в конфигурации Lynx view |
| Web | — |

Установи локальный архив через `bun add ./lynx-lab-sqlite-0.0.0-development.2.tgz`.
На iOS выполни `bundle exec pod install` в папке `ios` хоста, добавь
`import LynxSQLite` и вызови `LynxSQLite.register(in: config)` перед созданием
Lynx view. Затем пересобери приложение.

На Android нужен D8/R8 с поддержкой метаданных Kotlin 2.x. Включённый
в Sparkling D8 4.0.52 (AGP 7.4.2) не компилирует зависимость AndroidX.
Для совместимости схем между версиями используй встроенные сортировки SQLite,
например `BINARY` или `NOCASE`. Сортировки Android вроде `LOCALIZED`
в поставляемом движке недоступны.

`openDatabase(name)` открывает файл в песочнице приложения. В фоновом потоке
Lynx вызывай `query(sql, params)` для чтения и `executeBatch(statements)`
для атомарной записи. Пакет принимает текст, конечные числа и `null`.
Для точных целых используй диапазон безопасных целых JavaScript. Завершай
работу с дескриптором через `close()`, даже если Lynx view уже закрывается.
`query` принимает запросы на чтение из кода приложения. Ограничивай число
строк в результате. Пример есть в [README](README.md).

В пакете используются нативные драйверы
[@sigx/lynx-sqlite 0.35.0](https://registry.npmjs.org/@sigx/lynx-sqlite/-/lynx-sqlite-0.35.0.tgz)
с сохранённой лицензией MIT.
