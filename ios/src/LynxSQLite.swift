import Lynx

public enum LynxSQLite {
    public static func register(in config: LynxConfig) {
        config.register(SqliteModule.self)
    }
}
