package com.radialorganizer.manager;

import com.radialorganizer.model.Photo;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Stream;

public class PhotoManager {
    private static final Set<String> SUPPORTED_EXTENSIONS = Set.of(
            ".jpg", ".jpeg", ".png", ".gif", ".bmp", ".webp"
    );

    public List<Photo> scanFolder(Path folder) throws IOException {
        if (folder == null || !Files.exists(folder) || !Files.isDirectory(folder)) {
            throw new IllegalArgumentException("Source folder is not a valid directory.");
        }

        List<Photo> photos = new ArrayList<>();
        try (Stream<Path> stream = Files.list(folder)) {
            stream.filter(Files::isRegularFile)
                    .filter(this::hasSupportedExtension)
                    .sorted(Comparator.comparing(p -> p.getFileName().toString().toLowerCase(Locale.ROOT)))
                    .forEach(path -> photos.add(toPhoto(path)));
        }
        return photos;
    }

    private boolean hasSupportedExtension(Path path) {
        String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
        for (String ext : SUPPORTED_EXTENSIONS) {
            if (name.endsWith(ext)) {
                return true;
            }
        }
        return false;
    }

    private Photo toPhoto(Path path) {
        long size = 0L;
        Instant modified = Instant.EPOCH;
        try {
            size = Files.size(path);
            modified = Files.getLastModifiedTime(path).toInstant();
        } catch (IOException ignored) {
            // Metadata is best-effort; unreadable files are still represented and handled at load time.
        }
        return new Photo(path, path.getFileName().toString(), size, modified);
    }
}
