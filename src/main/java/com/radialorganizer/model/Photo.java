package com.radialorganizer.model;

import java.nio.file.Path;
import java.time.Instant;

public class Photo {
    private Path path;
    private String fileName;
    private final long sizeBytes;
    private final Instant modifiedAt;
    private boolean unreadable;

    public Photo(Path path, String fileName, long sizeBytes, Instant modifiedAt) {
        this.path = path;
        this.fileName = fileName;
        this.sizeBytes = sizeBytes;
        this.modifiedAt = modifiedAt;
    }

    public Path getPath() { return path; }
    public void setPath(Path path) { this.path = path; }
    public String getFileName() { return fileName; }
    public void setFileName(String fileName) { this.fileName = fileName; }
    public long getSizeBytes() { return sizeBytes; }
    public Instant getModifiedAt() { return modifiedAt; }

    public boolean isUnreadable() { return unreadable; }
    public void setUnreadable(boolean unreadable) { this.unreadable = unreadable; }
}
