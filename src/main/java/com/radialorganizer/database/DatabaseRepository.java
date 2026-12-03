package com.radialorganizer.database;

import com.radialorganizer.model.Destination;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class DatabaseRepository {
    private final DatabaseConnection databaseConnection;

    public DatabaseRepository(DatabaseConnection databaseConnection) {
        this.databaseConnection = databaseConnection;
    }

    public List<Destination> getAllDestinations() throws SQLException {
        String sql = "SELECT id, folder_name, folder_path, shortcut, position, color, is_active FROM destinations ORDER BY id ASC";
        List<Destination> results = new ArrayList<>();
        try (Connection conn = databaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                results.add(mapDestination(rs));
            }
        }
        return results;
    }

    public int getDestinationCount() throws SQLException {
        String sql = "SELECT COUNT(*) FROM destinations";
        try (Connection conn = databaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            return rs.next() ? rs.getInt(1) : 0;
        }
    }

    public Optional<Destination> findByPath(String folderPath) throws SQLException {
        String sql = "SELECT id, folder_name, folder_path, shortcut, position, color, is_active FROM destinations WHERE folder_path = ?";
        try (Connection conn = databaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, folderPath);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(mapDestination(rs));
                }
            }
        }
        return Optional.empty();
    }

    public Destination addDestination(String folderName, String folderPath) throws SQLException {
        String sql = "INSERT INTO destinations (folder_name, folder_path, shortcut, position, color, is_active) VALUES (?, ?, NULL, NULL, NULL, 1)";
        try (Connection conn = databaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, folderName);
            ps.setString(2, folderPath);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                int id = keys.next() ? keys.getInt(1) : -1;
                return new Destination(id, folderName, folderPath, null, null, null, true);
            }
        }
    }

    public void updateDestinationName(int id, String folderName) throws SQLException {
        String sql = "UPDATE destinations SET folder_name = ? WHERE id = ?";
        try (Connection conn = databaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, folderName);
            ps.setInt(2, id);
            ps.executeUpdate();
        }
    }

    public void updateDestinationPath(int id, String folderPath) throws SQLException {
        String sql = "UPDATE destinations SET folder_path = ? WHERE id = ?";
        try (Connection conn = databaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, folderPath);
            ps.setInt(2, id);
            ps.executeUpdate();
        }
    }

    public void deleteDestination(int id) throws SQLException {
        String sql = "DELETE FROM destinations WHERE id = ?";
        try (Connection conn = databaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, id);
            ps.executeUpdate();
        }
    }

    public Optional<String> getSetting(String key) throws SQLException {
        String sql = "SELECT setting_value FROM settings WHERE setting_key = ?";
        try (Connection conn = databaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, key);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return Optional.ofNullable(rs.getString(1));
                }
            }
        }
        return Optional.empty();
    }

    public void setSetting(String key, String value) throws SQLException {
        String sql = """
            INSERT INTO settings (setting_key, setting_value) VALUES (?, ?)
            ON CONFLICT(setting_key) DO UPDATE SET setting_value = excluded.setting_value
            """;
        try (Connection conn = databaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, key);
            ps.setString(2, value);
            ps.executeUpdate();
        }
    }

    private Destination mapDestination(ResultSet rs) throws SQLException {
        int id = rs.getInt("id");
        String folderName = rs.getString("folder_name");
        String folderPath = rs.getString("folder_path");
        String shortcut = rs.getString("shortcut");
        int positionValue = rs.getInt("position");
        Integer position = rs.wasNull() ? null : positionValue;
        String color = rs.getString("color");
        boolean isActive = rs.getInt("is_active") == 1;
        return new Destination(id, folderName, folderPath, shortcut, position, color, isActive);
    }
}
