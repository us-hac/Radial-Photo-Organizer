package com.radialorganizer.model;

import java.time.Instant;

public class SortingSession {
    private long id;
    private String sourceFolder;
    private Instant startedAt;
    private Instant completedAt;
    private SessionStatus status;

    public SortingSession() {}

    public SortingSession(long id, String sourceFolder, Instant startedAt, Instant completedAt, SessionStatus status) {
        this.id = id;
        this.sourceFolder = sourceFolder;
        this.startedAt = startedAt;
        this.completedAt = completedAt;
        this.status = status;
    }

    public long getId() { return id; }
    public void setId(long id) { this.id = id; }
    public String getSourceFolder() { return sourceFolder; }
    public void setSourceFolder(String sourceFolder) { this.sourceFolder = sourceFolder; }
    public Instant getStartedAt() { return startedAt; }
    public void setStartedAt(Instant startedAt) { this.startedAt = startedAt; }
    public Instant getCompletedAt() { return completedAt; }
    public void setCompletedAt(Instant completedAt) { this.completedAt = completedAt; }
    public SessionStatus getStatus() { return status; }
    public void setStatus(SessionStatus status) { this.status = status; }
}
