package com.radialorganizer.manager;

import com.radialorganizer.database.DatabaseRepository;
import com.radialorganizer.model.Destination;

import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

public class FolderManager {
    private final DatabaseRepository repository;

    public FolderManager(DatabaseRepository repository) {
        this.repository = repository;
    }

    public List<Destination> getAllDestinations() throws SQLException {
        return repository.getAllDestinations();
    }

    public int getDestinationCount() throws SQLException {
        return repository.getDestinationCount();
    }

    public Destination addDestination(String folderName, String folderPath) throws SQLException {
        String normalizedName = validateName(folderName);
        Path normalizedPath = validateDirectoryPath(folderPath);
        String pathString = normalizedPath.toString();

        Optional<Destination> existing = repository.findByPath(pathString);
        if (existing.isPresent()) {
            throw new IllegalArgumentException("A destination with this folder path already exists.");
        }
        // Also check case-insensitively for Windows paths by comparing normalized strings.
        for (Destination d : repository.getAllDestinations()) {
            if (pathsEqual(d.getFolderPath(), pathString)) {
                throw new IllegalArgumentException("A destination with this folder path already exists.");
            }
        }
        return repository.addDestination(normalizedName, pathString);
    }

    public void renameDestination(int id, String newName) throws SQLException {
        String normalizedName = validateName(newName);
        repository.updateDestinationName(id, normalizedName);
    }

    public void changeDestinationPath(int id, String newFolderPath) throws SQLException {
        Path normalizedPath = validateDirectoryPath(newFolderPath);
        String pathString = normalizedPath.toString();
        for (Destination d : repository.getAllDestinations()) {
            if (d.getId() != id && pathsEqual(d.getFolderPath(), pathString)) {
                throw new IllegalArgumentException("A destination with this folder path already exists.");
            }
        }
        repository.updateDestinationPath(id, pathString);
    }

    public void removeDestination(int id) throws SQLException {
        // Only removes the app record. The real folder on disk is never touched.
        repository.deleteDestination(id);
    }

    private String validateName(String folderName) {
        if (folderName == null || folderName.trim().isEmpty()) {
            throw new IllegalArgumentException("Display name cannot be empty.");
        }
        return folderName.trim();
    }

    private Path validateDirectoryPath(String folderPath) {
        if (folderPath == null || folderPath.trim().isEmpty()) {
            throw new IllegalArgumentException("Folder path cannot be empty.");
        }
        try {
            Path path = Paths.get(folderPath.trim()).toAbsolutePath().normalize();
            if (!Files.exists(path)) {
                throw new IllegalArgumentException("Folder path does not exist: " + path);
            }
            if (!Files.isDirectory(path)) {
                throw new IllegalArgumentException("Path is not a directory: " + path);
            }
            return path;
        } catch (InvalidPathException e) {
            throw new IllegalArgumentException("Invalid folder path: " + folderPath, e);
        }
    }

    private boolean pathsEqual(String a, String b) {
        if (a == null || b == null) return false;
        return a.equalsIgnoreCase(b);
    }
}
