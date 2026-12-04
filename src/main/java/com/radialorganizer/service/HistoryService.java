package com.radialorganizer.service;

import com.radialorganizer.database.DatabaseRepository;
import com.radialorganizer.model.DuplicatePolicy;
import com.radialorganizer.model.SessionStatus;
import com.radialorganizer.model.SortStatus;
import com.radialorganizer.model.SortingRecord;
import com.radialorganizer.model.SortingSession;

import java.sql.SQLException;
import java.time.Instant;
import java.util.List;

public class HistoryService {
    private final DatabaseRepository repository;

    public HistoryService(DatabaseRepository repository) {
        this.repository = repository;
    }

    public SortingSession startSession(String sourceFolder) throws SQLException {
        return repository.createSession(sourceFolder, Instant.now());
    }

    public void completeSession(long sessionId) throws SQLException {
        if (sessionId <= 0) return;
        repository.completeSession(sessionId, Instant.now());
    }

    public long getSuccessfulCount() throws SQLException {
        return repository.countByStatus(SortStatus.SUCCESS);
    }

    public long getFailedCount() throws SQLException {
        return repository.countByStatus(SortStatus.FAILED);
    }

    public List<SortingRecord> getRecent(int limit) throws SQLException {
        return repository.getRecentHistory(limit);
    }

    public DuplicatePolicy getDuplicatePolicy() throws SQLException {
        return repository.getDuplicatePolicy();
    }

    public void setDuplicatePolicy(DuplicatePolicy policy) throws SQLException {
        repository.setDuplicatePolicy(policy);
    }

    public boolean getRadialConfirmOnKey() throws SQLException {
        return Boolean.parseBoolean(repository.getSetting(DatabaseRepository.SETTING_RADIAL_CONFIRM_ON_KEY)
                .orElse("false"));
    }

    public void setRadialConfirmOnKey(boolean confirmOnKey) throws SQLException {
        repository.setSetting(DatabaseRepository.SETTING_RADIAL_CONFIRM_ON_KEY, Boolean.toString(confirmOnKey));
    }
}
