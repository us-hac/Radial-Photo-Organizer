package com.radialorganizer.database;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;

public final class DatabaseConnection {
    private static final String APP_FOLDER_NAME = "RadialPhotoOrganizer";
    private static final String DB_FILE_NAME = "app.db";
    private static final String JDBC_URL_PREFIX = "jdbc:sqlite:";

    private final String jdbcUrl;

    public DatabaseConnection() {
        Path dbPath = resolveDatabasePath();
        this.jdbcUrl = JDBC_URL_PREFIX + dbPath.toAbsolutePath();
    }

    private Path resolveDatabasePath() {
        String appData = System.getenv("APPDATA");
        Path baseDir;
        if (appData != null && !appData.isBlank()) {
            baseDir = Paths.get(appData, APP_FOLDER_NAME);
        } else {
            // Fallback for unusual environments; still keeps DB in a per-user location.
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
        }
    }

    public String getJdbcUrl() {
        return jdbcUrl;
    }
}
