package com.radialorganizer.service;

import com.radialorganizer.database.DatabaseRepository;
import com.radialorganizer.model.BatchResult;
import com.radialorganizer.model.DuplicatePolicy;
import com.radialorganizer.model.SortMode;
import com.radialorganizer.model.SortResult;
import com.radialorganizer.model.SortStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;

public class SortingService {
    private static final Logger log = LoggerFactory.getLogger(SortingService.class);

    private final DatabaseRepository repository;
    private final MoveStrategy moveStrategy;

    public SortingService(DatabaseRepository repository) {
        this(repository, new DefaultMoveStrategy());
    }

    public SortingService(DatabaseRepository repository, MoveStrategy moveStrategy) {
        this.repository = Objects.requireNonNull(repository, "repository");
        this.moveStrategy = Objects.requireNonNull(moveStrategy, "moveStrategy");
    }

    public void recoverInterruptedOnStartup() {
        try {
            int updated = repository.markPendingAsInterrupted("Operation interrupted before completion (app restart).");
            if (updated > 0) {
                log.warn("Marked {} pending sorting history rows as INTERRUPTED on startup. No files were modified.", updated);
            }
        } catch (Exception e) {
            log.error("Failed to recover interrupted sorting history rows on startup.", e);
        }
    }

    public BatchResult sortFiles(List<Path> sources, Path destination, DuplicatePolicy policy, long sessionId) {
        return sortFiles(sources, destination, policy, sessionId, null);
    }

    public BatchResult sortFiles(List<Path> sources, Path destination, DuplicatePolicy policy, long sessionId,
                                 Consumer<Progress> progressCallback) {
        Objects.requireNonNull(sources, "sources");
        Objects.requireNonNull(destination, "destination");
        DuplicatePolicy effectivePolicy = policy == null ? DuplicatePolicy.RENAME : policy;

        BatchResult batch = new BatchResult();
        Set<String> reservedNames = new HashSet<>();

        String destError = validateDestination(destination);
        if (destError != null) {
            log.warn("Batch rejected due to destination validation failure: {}", destError);
            for (Path src : sources) {
                String name = safeFileName(src);
                SortResult r = SortResult.failed(src, name, destError);
                batch.add(r);
                recordTerminalResult(sessionId, src, name, r);
                if (progressCallback != null) progressCallback.accept(new Progress(batch.getResults().size(), sources.size(), r));
            }
            return batch;
        }

        int total = sources.size();
        for (int i = 0; i < sources.size(); i++) {
            Path src = sources.get(i);
            String originalName = safeFileName(src);
            SortResult result = processSingle(src, destination, effectivePolicy, sessionId, reservedNames, batch);
            batch.add(result);
            if (progressCallback != null) {
                progressCallback.accept(new Progress(i + 1, total, result));
            }
            if (batch.isCancelled()) {
                // Remaining files untouched and not recorded.
                break;
            }
        }

        return batch;
    }

    private SortResult processSingle(Path src, Path destination, DuplicatePolicy policy, long sessionId,
                                     Set<String> reservedNames, BatchResult batch) {
        String originalName = safeFileName(src);

        String sourceError = validateSource(src);
        if (sourceError != null) {
            SortResult r = SortResult.failed(src, originalName, sourceError);
            recordTerminalResult(sessionId, src, originalName, r);
            return r;
        }

        String invalidMoveError = validateMoveTarget(src, destination);
        if (invalidMoveError != null) {
            SortResult r = SortResult.failed(src, originalName, invalidMoveError);
            recordTerminalResult(sessionId, src, originalName, r);
            return r;
        }

        long historyId = -1;
        try {
            historyId = repository.insertPendingHistory(sessionId, src.toAbsolutePath().normalize().toString(),
                    originalName, Instant.now(), SortMode.STANDALONE);
        } catch (Exception e) {
            log.error("Failed to write PENDING history for {}", src, e);
            return SortResult.failed(src, originalName, "Could not record operation before move: " + userMessage(e));
        }

        try {
            ResolveResult resolved = resolveTarget(src, destination, policy, reservedNames);
            if (resolved.cancelled) {
                batch.setCancelled(true);
                repository.updateHistoryResult(historyId, SortStatus.SKIPPED, null, null, Instant.now(),
                        "Batch cancelled by duplicate policy.");
                return SortResult.skipped(src, originalName, "Batch cancelled due to duplicate filename.");
            }
            if (resolved.skipped) {
                repository.updateHistoryResult(historyId, SortStatus.SKIPPED, null, null, Instant.now(),
                        resolved.message);
                return SortResult.skipped(src, originalName, resolved.message);
            }

            Path finalTarget = resolved.target;
            reservedNames.add(key(finalTarget.getFileName().toString()));

            moveWithConflictGuard(src, finalTarget, policy, reservedNames);

            String destPathStr = finalTarget.toAbsolutePath().normalize().toString();
            String finalName = finalTarget.getFileName().toString();
            repository.updateHistoryResult(historyId, SortStatus.SUCCESS, destPathStr, finalName, Instant.now(), null);
            return SortResult.success(src, originalName, finalTarget);
        } catch (Exception e) {
            String msg = userMessage(e);
            log.error("Move failed for {} -> {}: {}", src, destination, msg, e);
            try {
                repository.updateHistoryResult(historyId, SortStatus.FAILED, null, null, Instant.now(), msg);
            } catch (Exception dbEx) {
                log.error("Failed to update FAILED history row {} for {}", historyId, src, dbEx);
            }
            return SortResult.failed(src, originalName, msg);
        }
    }

    private void moveWithConflictGuard(Path src, Path target, DuplicatePolicy policy, Set<String> reservedNames) throws IOException {
        Path currentTarget = target;
        int attempts = 0;
        while (true) {
            attempts++;
            try {
                moveStrategy.move(src, currentTarget);
                return;
            } catch (FileAlreadyExistsException exists) {
                reservedNames.remove(key(currentTarget.getFileName().toString()));
                if (policy == DuplicatePolicy.RENAME) {
                    currentTarget = nextRenameCandidate(currentTarget.getParent(), src.getFileName().toString(), reservedNames);
                    reservedNames.add(key(currentTarget.getFileName().toString()));
                    log.info("Target appeared during move, re-applying RENAME for {} -> {}", src, currentTarget);
                    if (attempts > 1000) {
                        throw new IOException("Too many filename conflicts while moving '" + src.getFileName() + "'.");
                    }
                } else if (policy == DuplicatePolicy.SKIP) {
                    throw new IOException("Destination file appeared during move; original kept in place.");
                } else {
                    throw new IOException("Destination file appeared during move; batch policy is CANCEL.");
                }
            }
        }
    }

    private ResolveResult resolveTarget(Path src, Path destination, DuplicatePolicy policy, Set<String> reservedNames) throws IOException {
        String originalName = src.getFileName().toString();
        Path candidate = destination.resolve(originalName);
        if (!existsCaseInsensitive(destination, originalName) && !reservedNames.contains(key(originalName))) {
            return ResolveResult.target(candidate);
        }

        return switch (policy) {
            case RENAME -> ResolveResult.target(nextRenameCandidate(destination, originalName, reservedNames));
            case SKIP -> ResolveResult.skipped("A file with the same name already exists in the destination.");
            case CANCEL -> ResolveResult.cancelled();
        };
    }

    private Path nextRenameCandidate(Path destination, String originalName, Set<String> reservedNames) throws IOException {
        String base;
        String ext;
        int dot = originalName.lastIndexOf('.');
        if (dot > 0) {
            base = originalName.substring(0, dot);
            ext = originalName.substring(dot);
        } else {
            base = originalName;
            ext = "";
        }
        for (int i = 1; i < 10_000; i++) {
            String candidateName = base + " (" + i + ")" + ext;
            if (reservedNames.contains(key(candidateName))) continue;
            if (existsCaseInsensitive(destination, candidateName)) continue;
            return destination.resolve(candidateName);
        }
        throw new IOException("Could not generate a unique filename for '" + originalName + "'.");
    }

    private boolean existsCaseInsensitive(Path dir, String fileName) throws IOException {
        Path exact = dir.resolve(fileName);
        if (Files.exists(exact)) return true;
        // Case-insensitive scan to be robust on Windows and other case-insensitive filesystems.
        try (var stream = Files.list(dir)) {
            String targetKey = key(fileName);
            return stream.anyMatch(p -> key(p.getFileName().toString()).equals(targetKey));
        }
    }

    private String validateSource(Path src) {
        if (src == null) return "Source file path is missing.";
        if (!Files.exists(src)) return "Source file no longer exists: " + src;
        if (!Files.isRegularFile(src)) return "Source is not a regular file: " + src;
        if (!Files.isReadable(src)) return "Source file is not readable: " + src;
        return null;
    }

    private String validateDestination(Path destination) {
        if (destination == null) return "Destination folder is missing.";
        try {
            if (Files.exists(destination)) {
                if (!Files.isDirectory(destination)) {
                    return "Destination is not a directory: " + destination;
                }
                if (!Files.isWritable(destination)) {
                    return "Destination folder is not writable: " + destination;
                }
                return null;
            }
            Files.createDirectories(destination);
            if (!Files.isDirectory(destination) || !Files.isWritable(destination)) {
                return "Destination folder could not be created or is not writable: " + destination;
            }
            return null;
        } catch (Exception e) {
            return "Destination folder is invalid or cannot be created: " + userMessage(e);
        }
    }

    private String validateMoveTarget(Path src, Path destination) {
        try {
            Path srcAbs = src.toAbsolutePath().normalize();
            Path dstAbs = destination.toAbsolutePath().normalize();

            Path srcParent = srcAbs.getParent();
            if (srcParent != null && srcParent.equals(dstAbs)) {
                return "File is already in the selected destination folder.";
            }
            if (srcParent != null && key(srcParent.toString()).equals(key(dstAbs.toString()))) {
                return "File is already in the selected destination folder.";
            }

            Path targetPath = dstAbs.resolve(srcAbs.getFileName().toString()).normalize();
            if (Files.exists(targetPath)) {
                if (Files.isDirectory(targetPath)) {
                    return "A folder with the same name exists at the destination.";
                }
                try {
                    if (Files.isSameFile(srcAbs, targetPath)) {
                        return "Source and destination refer to the same file.";
                    }
                } catch (IOException ignored) {
                    // Fall through to case-insensitive path check
                }
            }
            // Case-insensitive path equality guard for Windows
            if (key(srcAbs.toString()).equals(key(targetPath.toString()))) {
                return "Source and destination refer to the same file.";
            }
            return null;
        } catch (InvalidPathException e) {
            return "Invalid path: " + userMessage(e);
        }
    }

    private void recordTerminalResult(long sessionId, Path src, String originalName, SortResult result) {
        try {
            long id = repository.insertPendingHistory(sessionId,
                    src == null ? "<unknown>" : src.toAbsolutePath().normalize().toString(),
                    originalName, Instant.now(), SortMode.STANDALONE);
            repository.updateHistoryResult(id, result.getStatus(),
                    result.getFinalPath() == null ? null : result.getFinalPath().toAbsolutePath().normalize().toString(),
                    result.getFinalFilename(), Instant.now(), result.getErrorMessage());
        } catch (Exception e) {
            log.error("Failed to persist history for pre-move outcome {} on {}", result.getStatus(), src, e);
        }
    }

    private String userMessage(Throwable e) {
        if (e == null) return "Unknown error.";
        String msg = e.getMessage();
        if (msg == null || msg.isBlank()) return e.getClass().getSimpleName();
        return msg;
    }

    private String safeFileName(Path src) {
        if (src == null) return "<unknown>";
        Path name = src.getFileName();
        return name == null ? src.toString() : name.toString();
    }

    private String key(String name) {
        return name == null ? "" : name.toLowerCase(Locale.ROOT);
    }

    public record Progress(int completed, int total, SortResult result) {}

    private static class ResolveResult { final Path target; final boolean skipped; final boolean cancelled; final String message; private ResolveResult(Path target, boolean skipped, boolean cancelled, String message){ this.target=target; this.skipped=skipped; this.cancelled=cancelled; this.message=message; }
        static ResolveResult target(Path t) { return new ResolveResult(t, false, false, null); }
        static ResolveResult skipped(String msg) { return new ResolveResult(null, true, false, msg); }
        static ResolveResult cancelled() { return new ResolveResult(null, false, true, null); }
    }
}

