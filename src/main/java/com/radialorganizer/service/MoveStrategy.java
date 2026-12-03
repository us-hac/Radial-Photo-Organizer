package com.radialorganizer.service;

import java.io.IOException;
import java.nio.file.Path;

@FunctionalInterface
public interface MoveStrategy {
    /**
     * Moves a single file to a pre-reserved final path in the destination directory.
     * Implementations must preserve original file when move cannot be verified.
     */
    void move(Path source, Path finalDestination) throws IOException;
}
