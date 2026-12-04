package com.radialorganizer.radial;

import com.radialorganizer.model.Destination;

import java.nio.file.Path;
import java.util.List;

/**
 * Builds the four fixed radial slots from the configured destinations. Pure logic (no JavaFX), so
 * it is covered by unit tests.
 */
public final class RadialSlotBuilder {
    private RadialSlotBuilder() {
    }

    /**
     * Always returns four slots in position order. Only active destinations with a unique valid
     * position appear; invalid or duplicate positions are ignored (the lowest id wins).
     */
    public static List<RadialSlot> build(List<Destination> destinations) {
        RadialSlot[] slots = {
                RadialSlot.empty(0),
                RadialSlot.empty(1),
                RadialSlot.empty(2),
                RadialSlot.empty(3)
        };
        boolean[] used = new boolean[RadialMenuConfig.SLOT_COUNT];
        for (Destination destination : DestinationPositions.sortedById(destinations)) {
            if (!destination.isActive()) {
                continue;
            }
            Integer position = destination.getPosition();
            if (!DestinationPositions.isValidSlot(position) || used[position]) {
                continue;
            }
            used[position] = true;
            slots[position] = RadialSlot.of(position, displayName(destination));
        }
        return List.of(slots);
    }

    /** Uses the destination's display name, never its folder path, with a safe path fallback. */
    public static String displayName(Destination destination) {
        if (destination == null) {
            return "destination";
        }
        String name = destination.getFolderName();
        if (name != null && !name.isBlank()) {
            return name.trim();
        }
        String path = destination.getFolderPath();
        if (path != null && !path.isBlank()) {
            try {
                Path fileName = Path.of(path).getFileName();
                if (fileName != null && !fileName.toString().isBlank()) {
                    return fileName.toString();
                }
            } catch (RuntimeException ignored) {
                // Fall through to the generic name.
            }
        }
        return "destination";
    }
}
