package com.radialorganizer.manager;

import com.radialorganizer.database.DatabaseRepository;
import com.radialorganizer.model.Destination;
import com.radialorganizer.radial.DestinationPositions;

import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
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
        Destination added = repository.addDestination(normalizedName, pathString);
        // Put the new destination in the first free radial slot, if one is available.
        Integer freeSlot = DestinationPositions.nextFreeSlot(repository.getAllDestinations());
        if (freeSlot != null) {
            repository.updateDestinationPosition(added.getId(), freeSlot);
            added.setPosition(freeSlot);
        }
        return added;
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
        // Deleting the row also frees its radial-menu slot.
        repository.deleteDestination(id);
    }

    /**
     * One-time startup backfill: assigns the first free menu slots to active destinations whose
     * positions are null, invalid or duplicated. Existing valid positions are never changed.
     *
     * <p>Runs only once so that a destination the user later sets to "None" is not silently
     * re-added on the next launch. The marker is written only after the assignments succeed.</p>
     *
     * @return number of destination rows updated
     */
    public int backfillMenuPositions() throws SQLException {
        if (Boolean.parseBoolean(repository
                .getSetting(DatabaseRepository.SETTING_RADIAL_POSITIONS_BACKFILLED)
                .orElse("false"))) {
            return 0;
        }
        List<Destination> destinations = repository.getAllDestinations();
        Map<Integer, Integer> assignments = DestinationPositions.planBackfill(destinations);
        for (Map.Entry<Integer, Integer> assignment : assignments.entrySet()) {
            repository.updateDestinationPosition(assignment.getKey(), assignment.getValue());
        }
        repository.setSetting(DatabaseRepository.SETTING_RADIAL_POSITIONS_BACKFILLED, "true");
        return assignments.size();
    }

    /**
     * Sets (or clears) a destination's menu position. If another destination owns the requested
     * slot, that destination is moved to None and returned so the caller can tell the user.
     */
    public Optional<Destination> setDestinationPosition(int id, Integer position) throws SQLException {
        if (position != null && !DestinationPositions.isValidSlot(position)) {
            throw new IllegalArgumentException("Menu position must be None, Top, Right, Bottom or Left.");
        }
        List<Destination> destinations = repository.getAllDestinations();
        Destination target = destinations.stream()
                .filter(destination -> destination.getId() == id)
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Destination not found."));

        Destination displaced = null;
        if (position != null) {
            displaced = DestinationPositions.findPositionConflict(destinations, id, position).orElse(null);
            if (displaced != null) {
                repository.updateDestinationPosition(displaced.getId(), null);
            }
        }
        repository.updateDestinationPosition(target.getId(), position);
        target.setPosition(position);
        return Optional.ofNullable(displaced);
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
