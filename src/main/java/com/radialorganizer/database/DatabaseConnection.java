package com.radialorganizer.database;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;

public class DatabaseConnection {
    private static final String APP_FOLDER_NAME = "RadialPhotoOrganizer";
    private static final String DB_FILE_NAME = "app.db";
    private static final String JDBC_URL_PREFIX = "jdbc:sqlite:";

    private final String jdbcUrl;
    private final Path appDataDir;

    public DatabaseConnection() {
        Path dbPath = resolveDatabasePath();
        this.appDataDir = dbPath.getParent();
        this.jdbcUrl = JDBC_URL_PREFIX + dbPath.toAbsolutePath();
    }

    private Path resolveDatabasePath() {
        String appData = System.getenv("APPDATA");
        Path baseDir;
        if (appData != null && !appData.isBlank()) {
            baseDir = Paths.get(appData, APP_FOLDER_NAME);
        } else {
            baseDir = Paths.get(System.getProperty("user.home"), "." + APP_FOLDER_NAME.toLowerCase());
        }
        try {
            Files.createDirectories(baseDir);
        } catch (IOException e) {
            throw new IllegalStateException("Unable to create app data directory: " + baseDir, e);
        }
        return baseDir.resolve(DB_FILE_NAME);
    }

    public Connection getConnection() throws SQLException {
        Connection connection = DriverManager.getConnection(jdbcUrl);
        try (Statement stmt = connection.createStatement()) {
            stmt.execute("PRAGMA foreign_keys = ON");
            stmt.execute("PRAGMA busy_timeout = 5000");
        }
        return connection;
    }

    public void initialize() throws SQLException {
        try (Connection connection = getConnection(); Statement stmt = connection.createStatement()) {
            stmt.executeUpdate("""
                CREATE TABLE IF NOT EXISTS destinations (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    folder_name TEXT NOT NULL,
                    folder_path TEXT NOT NULL UNIQUE,
                    shortcut TEXT,
                    position INTEGER,
                    color TEXT,
                    is_active INTEGER NOT NULL DEFAULT 1
                )
                """);
            stmt.executeUpdate("""
                CREATE TABLE IF NOT EXISTS settings (
                    setting_key TEXT PRIMARY KEY,
                    setting_value TEXT
                )
                """);
            stmt.executeUpdate("""
                CREATE TABLE IF NOT EXISTS sorting_sessions (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    source_folder TEXT NOT NULL,
                    started_at TEXT NOT NULL,
                    completed_at TEXT,
                    status TEXT NOT NULL
                )
                """);
            stmt.executeUpdate("""
                CREATE TABLE IF NOT EXISTS sorting_history (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    session_id INTEGER,
                    source_path TEXT NOT NULL,
                    destination_path TEXT,
                    original_filename TEXT NOT NULL,
                    final_filename TEXT,
                    timestamp TEXT NOT NULL,
                    status TEXT NOT NULL,
                    mode TEXT NOT NULL,
                    error_message TEXT,
                    FOREIGN KEY(session_id) REFERENCES sorting_sessions(id)
                )
                """);
            stmt.executeUpdate("CREATE INDEX IF NOT EXISTS idx_sorting_history_timestamp ON sorting_history(timestamp)");
        }
    }

    public String getJdbcUrl() {
        return jdbcUrl;
    }

    public Path getAppDataDir() {
        return appDataDir;
    }
}

