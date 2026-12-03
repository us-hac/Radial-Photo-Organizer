package com.radialorganizer.model;

import java.nio.file.Path;
import java.time.Instant;

public class SortingRecord {
    private long id;
    private long sessionId;
    private String sourcePath;
    private String destinationPath;
    private String originalFilename;
    private String finalFilename;
    private Instant timestamp;
    private SortStatus status;
    private SortMode mode;
    private String errorMessage;

    public SortingRecord() {}

    public SortingRecord(long id, long sessionId, String sourcePath, String destinationPath,
                         String originalFilename, String finalFilename, Instant timestamp,
                         SortStatus status, SortMode mode, String errorMessage) {
        this.id = id;
        this.sessionId = sessionId;
        this.sourcePath = sourcePath;
        this.destinationPath = destinationPath;
        this.originalFilename = originalFilename;
        this.finalFilename = finalFilename;
        this.timestamp = timestamp;
        this.status = status;
        this.mode = mode;
        this.errorMessage = errorMessage;
    }

    public long getId() { return id; }
    public void setId(long id) { this.id = id; }
    public long getSessionId() { return sessionId; }
    public void setSessionId(long sessionId) { this.sessionId = sessionId; }
    public String getSourcePath() { return sourcePath; }
    public void setSourcePath(String sourcePath) { this.sourcePath = sourcePath; }
    public String getDestinationPath() { return destinationPath; }
    public void setDestinationPath(String destinationPath) { this.destinationPath = destinationPath; }
    public String getOriginalFilename() { return originalFilename; }
    public void setOriginalFilename(String originalFilename) { this.originalFilename = originalFilename; }
    public String getFinalFilename() { return finalFilename; }
    public void setFinalFilename(String finalFilename) { this.finalFilename = finalFilename; }
    public Instant getTimestamp() { return timestamp; }
    public void setTimestamp(Instant timestamp) { this.timestamp = timestamp; }
    public SortStatus getStatus() { return status; }
    public void setStatus(SortStatus status) { this.status = status; }
    public SortMode getMode() { return mode; }
    public void setMode(SortMode mode) { this.mode = mode; }
    public String getErrorMessage() { return errorMessage; }
    public void setErrorMessage(String errorMessage) { this.errorMessage = errorMessage; }

    public Path sourceAsPath() { return sourcePath == null ? null : Path.of(sourcePath); }
    public Path destinationAsPath() { return destinationPath == null ? null : Path.of(destinationPath); }
}
