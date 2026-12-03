package com.radialorganizer.model;

import java.nio.file.Path;

public class SortResult {
    private final Path sourcePath;
    private final String originalFilename;
    private final SortStatus status;
    private final Path finalPath;
    private final String finalFilename;
    private final String errorMessage;

    public SortResult(Path sourcePath, String originalFilename, SortStatus status,
                      Path finalPath, String finalFilename, String errorMessage) {
        this.sourcePath = sourcePath;
        this.originalFilename = originalFilename;
        this.status = status;
        this.finalPath = finalPath;
        this.finalFilename = finalFilename;
        this.errorMessage = errorMessage;
    }

    public static SortResult success(Path source, String originalFilename, Path finalPath) {
        Path fp = finalPath;
        return new SortResult(source, originalFilename, SortStatus.SUCCESS, fp,
                fp == null ? null : fp.getFileName().toString(), null);
    }

    public static SortResult skipped(Path source, String originalFilename, String reason) {
        return new SortResult(source, originalFilename, SortStatus.SKIPPED, null, null, reason);
    }

    public static SortResult failed(Path source, String originalFilename, String reason) {
        return new SortResult(source, originalFilename, SortStatus.FAILED, null, null, reason);
    }

    public Path getSourcePath() { return sourcePath; }
    public String getOriginalFilename() { return originalFilename; }
    public SortStatus getStatus() { return status; }
    public Path getFinalPath() { return finalPath; }
    public String getFinalFilename() { return finalFilename; }
    public String getErrorMessage() { return errorMessage; }

    public boolean isSuccess() { return status == SortStatus.SUCCESS; }
    public boolean isSkipped() { return status == SortStatus.SKIPPED; }
    public boolean isFailed() { return status == SortStatus.FAILED; }
}
