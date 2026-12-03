package com.radialorganizer.service;

import com.radialorganizer.database.DatabaseConnection;
import com.radialorganizer.database.DatabaseRepository;
import com.radialorganizer.model.BatchResult;
import com.radialorganizer.model.DuplicatePolicy;
import com.radialorganizer.model.SortResult;
import com.radialorganizer.model.SortStatus;
import com.radialorganizer.model.SortingRecord;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SortingServiceTest {

    @TempDir
    Path tempDir;

    // Helper: create isolated DB using a test subclass that points at a temp directory.
    private TestContext ctx() throws Exception {
        Path appData = tempDir.resolve("appdata");
        Files.createDirectories(appData);
        // Temporarily set APPDATA via ProcessBuilder environment not possible in-process; use a small shim.
        DatabaseConnection conn = new DatabaseConnectionForTest(appData);
        conn.initialize();
        DatabaseRepository repo = new DatabaseRepository(conn);
        return new TestContext(conn, repo, new SortingService(repo));
    }

    private static class DatabaseConnectionForTest extends DatabaseConnection {
        private final String jdbcUrl;
        private final Path appDir;
        DatabaseConnectionForTest(Path appDataBase) {
            super(); // will resolve real APPDATA; override by reflection-ish: easier to just set fields via Paths
            // Workaround: build our own URL; but fields are private. We'll use a dedicated subclass approach by
            // constructing with a fake env through a wrapper. Simpler: create DB file directly and use JDBC URL.
            this.appDir = appDataBase.resolve("RadialPhotoOrganizer");
            try { Files.createDirectories(appDir); } catch (IOException e) { throw new RuntimeException(e); }
            this.jdbcUrl = "jdbc:sqlite:" + appDir.resolve("app.db").toAbsolutePath();
        }
        @Override public java.sql.Connection getConnection() throws java.sql.SQLException {
            java.sql.Connection c = java.sql.DriverManager.getConnection(jdbcUrl);
            try (var stmt = c.createStatement()) { stmt.execute("PRAGMA foreign_keys = ON"); stmt.execute("PRAGMA busy_timeout = 5000"); }
            return c;
        }
        @Override public String getJdbcUrl() { return jdbcUrl; }
        @Override public Path getAppDataDir() { return appDir; }
    }

    private record TestContext(DatabaseConnection conn, DatabaseRepository repo, SortingService service) {}

    private Path createFile(Path dir, String name, String content) throws IOException {
        Path p = dir.resolve(name);
        Files.createDirectories(p.getParent());
        Files.writeString(p, content);
        return p;
    }

    private String read(Path p) throws IOException { return Files.readString(p); }

    @Test
    void singleMoveSuccess() throws Exception {
        TestContext c = ctx();
        Path srcDir = tempDir.resolve("src"); Files.createDirectories(srcDir);
        Path dstDir = tempDir.resolve("dst"); Files.createDirectories(dstDir);
        Path src = createFile(srcDir, "photo.jpg", "hello");

        BatchResult result = c.service.sortFiles(List.of(src), dstDir, DuplicatePolicy.RENAME, -1);

        assertEquals(1, result.getMovedCount());
        assertEquals(0, result.getFailedCount());
        assertTrue(Files.exists(dstDir.resolve("photo.jpg")));
        assertFalse(Files.exists(src));
        SortResult r = result.getResults().get(0);
        assertEquals(SortStatus.SUCCESS, r.getStatus());
        assertEquals("photo.jpg", r.getFinalFilename());

        List<SortingRecord> history = c.repo.getAllHistory();
        assertEquals(1, history.size());
        assertEquals(SortStatus.SUCCESS, history.get(0).getStatus());
        assertEquals(src.toAbsolutePath().normalize().toString(), history.get(0).getSourcePath());
        assertNotNull(history.get(0).getDestinationPath());
    }

    @Test
    void multiMoveSuccess() throws Exception {
        TestContext c = ctx();
        Path srcDir = tempDir.resolve("src"); Files.createDirectories(srcDir);
        Path dstDir = tempDir.resolve("dst"); Files.createDirectories(dstDir);
        Path a = createFile(srcDir, "a.jpg", "aaa");
        Path b = createFile(srcDir, "b.jpg", "bbb");
        Path d = createFile(srcDir, "c.jpg", "ccc");

        BatchResult result = c.service.sortFiles(List.of(a, b, d), dstDir, DuplicatePolicy.RENAME, -1);

        assertEquals(3, result.getMovedCount());
        assertTrue(Files.exists(dstDir.resolve("a.jpg")));
        assertTrue(Files.exists(dstDir.resolve("b.jpg")));
        assertTrue(Files.exists(dstDir.resolve("c.jpg")));
        assertEquals(3, c.repo.countByStatus(SortStatus.SUCCESS));
    }

    @Test
    void duplicateRenameGeneratesSequence() throws Exception {
        TestContext c = ctx();
        Path srcDir = tempDir.resolve("src"); Files.createDirectories(srcDir);
        Path dstDir = tempDir.resolve("dst"); Files.createDirectories(dstDir);
        createFile(dstDir, "photo.jpg", "existing");
        Path src1 = createFile(srcDir, "photo.jpg", "new1");
        Path src2 = createFile(srcDir, "sub/photo.jpg", "new2");
        Path src3 = createFile(srcDir, "sub2/photo.jpg", "new3");

        BatchResult r = c.service.sortFiles(List.of(src1, src2, src3), dstDir, DuplicatePolicy.RENAME, -1);

        assertEquals(3, r.getMovedCount());
        assertEquals("existing", read(dstDir.resolve("photo.jpg"))); // never overwritten
        assertEquals("new1", read(dstDir.resolve("photo (1).jpg")));
        assertEquals("new2", read(dstDir.resolve("photo (2).jpg")));
        assertEquals("new3", read(dstDir.resolve("photo (3).jpg")));
    }

    @Test
    void duplicateSkipLeavesOriginal() throws Exception {
        TestContext c = ctx();
        Path srcDir = tempDir.resolve("src"); Files.createDirectories(srcDir);
        Path dstDir = tempDir.resolve("dst"); Files.createDirectories(dstDir);
        createFile(dstDir, "photo.jpg", "existing");
        Path src = createFile(srcDir, "photo.jpg", "new");

        BatchResult r = c.service.sortFiles(List.of(src), dstDir, DuplicatePolicy.SKIP, -1);

        assertEquals(0, r.getMovedCount());
        assertEquals(1, r.getSkippedCount());
        assertTrue(Files.exists(src));
        assertEquals("new", read(src));
        assertEquals("existing", read(dstDir.resolve("photo.jpg")));
        assertEquals(SortStatus.SKIPPED, c.repo.getAllHistory().get(0).getStatus());
    }

    @Test
    void duplicateCancelStopsBatchKeepsMoved() throws Exception {
        TestContext c = ctx();
        Path srcDir = tempDir.resolve("src"); Files.createDirectories(srcDir);
        Path dstDir = tempDir.resolve("dst"); Files.createDirectories(dstDir);
        Path a = createFile(srcDir, "a.jpg", "aaa");
        createFile(dstDir, "b.jpg", "existing");
        Path b = createFile(srcDir, "b.jpg", "bbb");
        Path d = createFile(srcDir, "c.jpg", "ccc");

        BatchResult r = c.service.sortFiles(List.of(a, b, d), dstDir, DuplicatePolicy.CANCEL, -1);

        assertTrue(r.isCancelled());
        assertEquals(1, r.getMovedCount()); // a moved
        assertEquals(1, r.getSkippedCount()); // b cancelled
        assertEquals(2, r.getResults().size()); // c untouched, not recorded
        assertTrue(Files.exists(dstDir.resolve("a.jpg")));
        assertTrue(Files.exists(srcDir.resolve("b.jpg")));
        assertTrue(Files.exists(srcDir.resolve("c.jpg")));
        assertEquals("existing", read(dstDir.resolve("b.jpg")));
        // Only a and b recorded (c untouched/not recorded)
        assertEquals(2, c.repo.getAllHistory().size());
    }
    @Test
    void moveIntoSameFolderFails() throws Exception {
        TestContext c = ctx();
        Path dir = tempDir.resolve("same"); Files.createDirectories(dir);
        Path src = createFile(dir, "photo.jpg", "data");

        BatchResult r = c.service.sortFiles(List.of(src), dir, DuplicatePolicy.RENAME, -1);

        assertEquals(1, r.getFailedCount());
        assertTrue(Files.exists(src));
        assertTrue(r.getResults().get(0).getErrorMessage().toLowerCase().contains("already"));
        assertEquals(SortStatus.FAILED, c.repo.getAllHistory().get(0).getStatus());
    }

    @Test
    void moveIntoFilePathFailsBatch() throws Exception {
        TestContext c = ctx();
        Path srcDir = tempDir.resolve("src"); Files.createDirectories(srcDir);
        Path src = createFile(srcDir, "photo.jpg", "data");
        Path fileDest = createFile(tempDir, "notadir.txt", "x");

        BatchResult r = c.service.sortFiles(List.of(src), fileDest, DuplicatePolicy.RENAME, -1);

        assertEquals(1, r.getFailedCount());
        assertTrue(Files.exists(src));
        assertTrue(r.getResults().get(0).getErrorMessage().toLowerCase().contains("not a directory"));
    }

    @Test
    void missingDestinationIsCreated() throws Exception {
        TestContext c = ctx();
        Path srcDir = tempDir.resolve("src"); Files.createDirectories(srcDir);
        Path src = createFile(srcDir, "photo.jpg", "data");
        Path dst = tempDir.resolve("new/nested/dest");

        BatchResult r = c.service.sortFiles(List.of(src), dst, DuplicatePolicy.RENAME, -1);

        assertEquals(1, r.getMovedCount());
        assertTrue(Files.exists(dst.resolve("photo.jpg")));
    }

    @Test
    void unreadableOrMissingSourceFails() throws Exception {
        TestContext c = ctx();
        Path dst = tempDir.resolve("dst"); Files.createDirectories(dst);
        Path missing = tempDir.resolve("src/missing.jpg");

        BatchResult r = c.service.sortFiles(List.of(missing), dst, DuplicatePolicy.RENAME, -1);

        assertEquals(1, r.getFailedCount());
        String msg = r.getResults().get(0).getErrorMessage().toLowerCase();
        assertTrue(msg.contains("not exist") || msg.contains("missing") || msg.contains("exist"));
        assertEquals(SortStatus.FAILED, c.repo.getAllHistory().get(0).getStatus());
    }

    @Test
    void crossDriveStyleMoveSuccess() throws Exception {
        TestContext c = ctx();
        Path srcDir = tempDir.resolve("src"); Files.createDirectories(srcDir);
        Path dstDir = tempDir.resolve("dst"); Files.createDirectories(dstDir);
        Path src = createFile(srcDir, "photo.jpg", "content-data");

        DefaultMoveStrategy forcedCopy = new DefaultMoveStrategy() {
            @Override protected boolean isSameFileStore(Path source, Path destinationDir) { return false; }
        };
        SortingService svc = new SortingService(c.repo, forcedCopy);

        BatchResult r = svc.sortFiles(List.of(src), dstDir, DuplicatePolicy.RENAME, -1);

        assertEquals(1, r.getMovedCount());
        assertFalse(Files.exists(src));
        assertEquals("content-data", read(dstDir.resolve("photo.jpg")));
        // no temp files left
        try (var s = Files.list(dstDir)) {
            assertTrue(s.noneMatch(p -> p.getFileName().toString().contains(".rop-part")));
        }
    }

    @Test
    void crossDriveCopyFailurePreservesOriginalAndCleansTemp() throws Exception {
        TestContext c = ctx();
        Path srcDir = tempDir.resolve("src"); Files.createDirectories(srcDir);
        Path dstDir = tempDir.resolve("dst"); Files.createDirectories(dstDir);
        Path src = createFile(srcDir, "photo.jpg", "important");

        DefaultMoveStrategy failing = new DefaultMoveStrategy() {
            @Override protected boolean isSameFileStore(Path source, Path destinationDir) { return false; }
            @Override protected void copyToTemp(Path source, Path tempFile) throws IOException {
                Files.writeString(tempFile, "partial");
                throw new IOException("Simulated copy failure");
            }
        };
        SortingService svc = new SortingService(c.repo, failing);

        BatchResult r = svc.sortFiles(List.of(src), dstDir, DuplicatePolicy.RENAME, -1);

        assertEquals(1, r.getFailedCount());
        assertTrue(Files.exists(src));
        assertEquals("important", read(src));
        assertFalse(Files.exists(dstDir.resolve("photo.jpg")));
        try (var s = Files.list(dstDir)) {
            assertTrue(s.noneMatch(p -> p.getFileName().toString().contains(".rop-part")));
        }
        assertEquals(SortStatus.FAILED, c.repo.getAllHistory().get(0).getStatus());
    }

    @Test
    void checksumMismatchDetectedAndOriginalPreserved() throws Exception {
        TestContext c = ctx();
        Path srcDir = tempDir.resolve("src"); Files.createDirectories(srcDir);
        Path dstDir = tempDir.resolve("dst"); Files.createDirectories(dstDir);
        Path src = createFile(srcDir, "photo.jpg", "original-data");

        DefaultMoveStrategy badChecksum = new DefaultMoveStrategy() {
            @Override protected boolean isSameFileStore(Path source, Path destinationDir) { return false; }
            @Override protected void verifyCopy(Path source, Path tempFile) throws IOException {
                throw new IOException("Copy verification failed: checksum mismatch.");
            }
        };
        SortingService svc = new SortingService(c.repo, badChecksum);

        BatchResult r = svc.sortFiles(List.of(src), dstDir, DuplicatePolicy.RENAME, -1);

        assertEquals(1, r.getFailedCount());
        assertTrue(Files.exists(src));
        assertEquals("original-data", read(src));
        assertFalse(Files.exists(dstDir.resolve("photo.jpg")));
        try (var s = Files.list(dstDir)) {
            assertTrue(s.noneMatch(p -> p.getFileName().toString().contains(".rop-part")));
        }
        assertTrue(r.getResults().get(0).getErrorMessage().toLowerCase().contains("checksum"));
    }

    @Test
    void historyRowsAndStatusesForEachOutcome() throws Exception {
        TestContext c = ctx();
        Path srcDir = tempDir.resolve("src"); Files.createDirectories(srcDir);
        Path dstDir = tempDir.resolve("dst"); Files.createDirectories(dstDir);
        Path ok = createFile(srcDir, "ok.jpg", "ok");
        createFile(dstDir, "skip.jpg", "existing");
        Path skip = createFile(srcDir, "skip.jpg", "skip");
        Path missing = srcDir.resolve("missing.jpg");

        SortingService svc = c.service;
        BatchResult r1 = svc.sortFiles(List.of(ok), dstDir, DuplicatePolicy.RENAME, -1);
        BatchResult r2 = svc.sortFiles(List.of(skip), dstDir, DuplicatePolicy.SKIP, -1);
        BatchResult r3 = svc.sortFiles(List.of(missing), dstDir, DuplicatePolicy.RENAME, -1);

        assertEquals(SortStatus.SUCCESS, r1.getResults().get(0).getStatus());
        assertEquals(SortStatus.SKIPPED, r2.getResults().get(0).getStatus());
        assertEquals(SortStatus.FAILED, r3.getResults().get(0).getStatus());

        List<SortingRecord> all = c.repo.getAllHistory();
        assertEquals(3, all.size());
        assertEquals(SortStatus.SUCCESS, all.get(0).getStatus());
        assertEquals(SortStatus.SKIPPED, all.get(1).getStatus());
        assertEquals(SortStatus.FAILED, all.get(2).getStatus());
        assertNotNull(all.get(2).getErrorMessage());
        // undo-needed fields present
        assertNotNull(all.get(0).getSourcePath());
        assertNotNull(all.get(0).getDestinationPath());
        assertNotNull(all.get(0).getOriginalFilename());
        assertNotNull(all.get(0).getFinalFilename());
        assertNotNull(all.get(0).getTimestamp());
    }

    @Test
    void startupRecoveryMarksPendingAsInterrupted() throws Exception {
        TestContext c = ctx();
        // simulate crash: insert PENDING and do not update
        long id = c.repo.insertPendingHistory(-1, "C:\\src\\a.jpg", "a.jpg", java.time.Instant.now(), com.radialorganizer.model.SortMode.STANDALONE);
        assertTrue(id > 0);
        assertEquals(1, c.repo.countByStatus(SortStatus.PENDING));

        c.service.recoverInterruptedOnStartup();

        assertEquals(0, c.repo.countByStatus(SortStatus.PENDING));
        assertEquals(1, c.repo.countByStatus(SortStatus.INTERRUPTED));
        SortingRecord rec = c.repo.getAllHistory().get(0);
        assertEquals(SortStatus.INTERRUPTED, rec.getStatus());
        assertNotNull(rec.getErrorMessage());
        // No file deletion/fixing - just DB status; we didn't create real files, the point is no deletion occurs.
    }

    @Test
    void neverOverwritesExistingOnRenameRaceGuard() throws Exception {
        TestContext c = ctx();
        Path srcDir = tempDir.resolve("src"); Files.createDirectories(srcDir);
        Path dstDir = tempDir.resolve("dst"); Files.createDirectories(dstDir);
        Path src = createFile(srcDir, "photo.jpg", "new");
        createFile(dstDir, "photo.jpg", "existing");

        // Strategy that simulates conflict on first move attempt by throwing FileAlreadyExistsException, then succeeds.
        class ConflictOnceStrategy extends DefaultMoveStrategy {
            boolean thrown = false;
            @Override protected boolean isSameFileStore(Path source, Path destinationDir) { return true; }
            @Override protected void sameDriveMove(Path source, Path finalDestination) throws IOException {
                if (!thrown) {
                    thrown = true;
                    throw new java.nio.file.FileAlreadyExistsException(finalDestination.toString());
                }
                super.sameDriveMove(source, finalDestination);
            }
        }
        SortingService svc = new SortingService(c.repo, new ConflictOnceStrategy());
        BatchResult r = svc.sortFiles(List.of(src), dstDir, DuplicatePolicy.RENAME, -1);

        assertEquals(1, r.getMovedCount());
        assertEquals("existing", read(dstDir.resolve("photo.jpg")));
        assertTrue(Files.exists(dstDir.resolve("photo (1).jpg")));
        assertEquals("new", read(dstDir.resolve("photo (1).jpg")));
    }
}


