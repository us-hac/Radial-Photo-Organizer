package com.radialorganizer.database;

import com.radialorganizer.model.Destination;
import com.radialorganizer.model.DuplicatePolicy;
import com.radialorganizer.model.SessionStatus;
import com.radialorganizer.model.SortMode;
import com.radialorganizer.model.SortStatus;
import com.radialorganizer.model.SortingRecord;
import com.radialorganizer.model.SortingSession;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class DatabaseRepository {
    public static final String SETTING_LAST_SOURCE_FOLDER = "last_source_folder";
    public static final String SETTING_DUPLICATE_POLICY = "duplicate_policy";
    public static final String SETTING_RADIAL_CONFIRM_ON_KEY = "radial_confirm_on_key";
    public static final String SETTING_RADIAL_POSITIONS_BACKFILLED = "radial_positions_backfilled";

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

    public void updateDestinationPosition(int id, Integer position) throws SQLException {
        String sql = "UPDATE destinations SET position = ? WHERE id = ?";
        try (Connection conn = databaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            if (position == null) {
                ps.setNull(1, java.sql.Types.INTEGER);
            } else {
                ps.setInt(1, position);
            }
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

    public DuplicatePolicy getDuplicatePolicy() throws SQLException {
        return DuplicatePolicy.fromString(getSetting(SETTING_DUPLICATE_POLICY).orElse(DuplicatePolicy.RENAME.name()));
    }

    public void setDuplicatePolicy(DuplicatePolicy policy) throws SQLException {
        setSetting(SETTING_DUPLICATE_POLICY, policy == null ? DuplicatePolicy.RENAME.name() : policy.name());
    }

    // ---- Sessions ----

    public SortingSession createSession(String sourceFolder, Instant startedAt) throws SQLException {
        String sql = "INSERT INTO sorting_sessions (source_folder, started_at, status) VALUES (?, ?, ?)";
        try (Connection conn = databaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, sourceFolder);
            ps.setString(2, startedAt.toString());
            ps.setString(3, SessionStatus.IN_PROGRESS.name());
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                long id = keys.next() ? keys.getLong(1) : -1;
                return new SortingSession(id, sourceFolder, startedAt, null, SessionStatus.IN_PROGRESS);
            }
        }
    }

    public void completeSession(long sessionId, Instant completedAt) throws SQLException {
        String sql = "UPDATE sorting_sessions SET status = ?, completed_at = ? WHERE id = ?";
        try (Connection conn = databaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, SessionStatus.COMPLETED.name());
            ps.setString(2, completedAt.toString());
            ps.setLong(3, sessionId);
            ps.executeUpdate();
        }
    }

    // ---- Sorting history ----

    public long insertPendingHistory(long sessionId, String sourcePath, String originalFilename, Instant timestamp, SortMode mode) throws SQLException {
        String sql = """
            INSERT INTO sorting_history
            (session_id, source_path, destination_path, original_filename, final_filename, timestamp, status, mode, error_message)
            VALUES (?, ?, NULL, ?, NULL, ?, ?, ?, NULL)
            """;
        try (Connection conn = databaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            if (sessionId > 0) {
                ps.setLong(1, sessionId);
            } else {
                ps.setNull(1, java.sql.Types.INTEGER);
            }
            ps.setString(2, sourcePath);
            ps.setString(3, originalFilename);
            ps.setString(4, timestamp.toString());
            ps.setString(5, SortStatus.PENDING.name());
            ps.setString(6, mode.name());
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                return keys.next() ? keys.getLong(1) : -1;
            }
        }
    }

    public void updateHistoryResult(long historyId, SortStatus status, String destinationPath,
                                    String finalFilename, Instant timestamp, String errorMessage) throws SQLException {
        String sql = """
            UPDATE sorting_history
            SET status = ?, destination_path = ?, final_filename = ?, timestamp = ?, error_message = ?
            WHERE id = ?
            """;
        try (Connection conn = databaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, status.name());
            ps.setString(2, destinationPath);
            ps.setString(3, finalFilename);
            ps.setString(4, timestamp.toString());
            ps.setString(5, errorMessage);
            ps.setLong(6, historyId);
            ps.executeUpdate();
        }
    }

    public int markPendingAsInterrupted(String message) throws SQLException {
        String sql = "UPDATE sorting_history SET status = ?, error_message = ? WHERE status = ?";
        try (Connection conn = databaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, SortStatus.INTERRUPTED.name());
            ps.setString(2, message);
            ps.setString(3, SortStatus.PENDING.name());
            return ps.executeUpdate();
        }
    }

    public long countByStatus(SortStatus status) throws SQLException {
        String sql = "SELECT COUNT(*) FROM sorting_history WHERE status = ?";
        try (Connection conn = databaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, status.name());
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getLong(1) : 0;
            }
        }
    }

    public List<SortingRecord> getRecentHistory(int limit) throws SQLException {
        String sql = """
            SELECT id, session_id, source_path, destination_path, original_filename, final_filename,
                   timestamp, status, mode, error_message
            FROM sorting_history
            ORDER BY datetime(timestamp) DESC, id DESC
            LIMIT ?
            """;
        List<SortingRecord> records = new ArrayList<>();
        try (Connection conn = databaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    records.add(mapHistory(rs));
                }
            }
        }
        return records;
    }

    public List<SortingRecord> getAllHistory() throws SQLException {
        String sql = """
            SELECT id, session_id, source_path, destination_path, original_filename, final_filename,
                   timestamp, status, mode, error_message
            FROM sorting_history ORDER BY id ASC
            """;
        List<SortingRecord> records = new ArrayList<>();
        try (Connection conn = databaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                records.add(mapHistory(rs));
            }
        }
        return records;
    }

    private Destination mapDestination(ResultSet rs) throws SQLException {
        int id = rs.getInt("id");
        String folderName = rs.getString("folder_name");
        String folderPath = rs.getString("folder_path");
        String shortcut = rs.getString("shortcut");
        Integer position = readPosition(rs.getObject("position"));
        String color = rs.getString("color");
        boolean isActive = rs.getInt("is_active") == 1;
        return new Destination(id, folderName, folderPath, shortcut, position, color, isActive);
    }

    /**
     * The position column is INTEGER, but older/hand-created databases may store numeric text.
     * Reads either representation and treats anything else as null ("not in the menu").
     */
    private Integer readPosition(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number number) {
            return number.intValue();
        }
        try {
            return Integer.parseInt(value.toString().trim());
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private SortingRecord mapHistory(ResultSet rs) throws SQLException {
        SortingRecord r = new SortingRecord();
        r.setId(rs.getLong("id"));
        long sessionId = rs.getLong("session_id");
        r.setSessionId(rs.wasNull() ? -1 : sessionId);
        r.setSourcePath(rs.getString("source_path"));
        r.setDestinationPath(rs.getString("destination_path"));
        r.setOriginalFilename(rs.getString("original_filename"));
        r.setFinalFilename(rs.getString("final_filename"));
        String ts = rs.getString("timestamp");
        r.setTimestamp(ts == null ? null : Instant.parse(ts));
        r.setStatus(SortStatus.valueOf(rs.getString("status")));
        r.setMode(SortMode.valueOf(rs.getString("mode")));
        r.setErrorMessage(rs.getString("error_message"));
        return r;
    }
}
