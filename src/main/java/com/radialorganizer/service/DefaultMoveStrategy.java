package com.radialorganizer.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.FileStore;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

public class DefaultMoveStrategy implements MoveStrategy {
    private static final Logger log = LoggerFactory.getLogger(DefaultMoveStrategy.class);

    @Override
    public void move(Path source, Path finalDestination) throws IOException {
        if (isSameFileStore(source, finalDestination.getParent())) {
            sameDriveMove(source, finalDestination);
        } else {
            crossDriveMove(source, finalDestination);
        }
    }

    protected boolean isSameFileStore(Path source, Path destinationDir) throws IOException {
        try {
            FileStore srcStore = Files.getFileStore(source);
            FileStore dstStore = Files.getFileStore(destinationDir);
            return srcStore.equals(dstStore);
        } catch (IOException e) {
            log.warn("Could not determine file stores for {} -> {}. Falling back to cross-drive move.", source, destinationDir, e);
            return false;
        }
    }

    protected void sameDriveMove(Path source, Path finalDestination) throws IOException {
        try {
            Files.move(source, finalDestination);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(source, finalDestination);
        }
    }

    protected void crossDriveMove(Path source, Path finalDestination) throws IOException {
        Path destDir = finalDestination.getParent();
        String finalName = finalDestination.getFileName().toString();
        Path tempFile = destDir.resolve(finalName + ".rop-part-" + java.util.UUID.randomUUID());
        try {
            copyToTemp(source, tempFile);
            verifyCopy(source, tempFile);
            commitTemp(tempFile, finalDestination);
            deleteSource(source);
        } catch (Exception e) {
            safeDeleteTemp(tempFile);
            if (e instanceof IOException ioe) {
                throw ioe;
            }
            throw new IOException("Cross-drive move failed: " + e.getMessage(), e);
        }
    }

    protected void copyToTemp(Path source, Path tempFile) throws IOException {
        Files.copy(source, tempFile, StandardCopyOption.COPY_ATTRIBUTES);
    }

    protected void verifyCopy(Path source, Path tempFile) throws IOException {
        long sourceSize = Files.size(source);
        long tempSize = Files.size(tempFile);
        if (sourceSize != tempSize) {
            throw new IOException("Copy verification failed: size mismatch (source=" + sourceSize + ", copy=" + tempSize + ").");
        }
        String sourceHash = sha256(source);
        String tempHash = sha256(tempFile);
        if (!sourceHash.equals(tempHash)) {
            throw new IOException("Copy verification failed: checksum mismatch.");
        }
    }

    protected String sha256(Path file) throws IOException {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (InputStream in = Files.newInputStream(file);
                 DigestInputStream dis = new DigestInputStream(in, digest)) {
                byte[] buffer = new byte[8192];
                while (dis.read(buffer) != -1) {
                    // consume
                }
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IOException("SHA-256 algorithm unavailable.", e);
        }
    }

    protected void commitTemp(Path tempFile, Path finalDestination) throws IOException {
        // Never use REPLACE_EXISTING. Atomic move if supported, else plain move.
        try {
            Files.move(tempFile, finalDestination, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(tempFile, finalDestination);
        } catch (FileAlreadyExistsException e) {
            throw e;
        }
    }

    protected void deleteSource(Path source) throws IOException {
        Files.deleteIfExists(source);
    }

    protected void safeDeleteTemp(Path tempFile) {
        if (tempFile == null) return;
        try {
            Files.deleteIfExists(tempFile);
        } catch (Exception ex) {
            log.warn("Failed to clean up temporary file after failed move: {}", tempFile, ex);
        }
    }
}
