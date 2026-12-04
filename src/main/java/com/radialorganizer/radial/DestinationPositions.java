package com.radialorganizer.radial;

import com.radialorganizer.model.Destination;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Pure rules for destination menu slots: which slot is free, how startup backfill works, and which
 * destination currently owns a requested slot.
 */
public final class DestinationPositions {
    private DestinationPositions() {
    }

    public static boolean isValidSlot(Integer position) {
        return position != null && RadialMenuConfig.isValidPosition(position);
    }

    public static Integer firstFreeSlot(Set<Integer> usedPositions) {
        for (int slot = 0; slot < RadialMenuConfig.SLOT_COUNT; slot++) {
            if (!usedPositions.contains(slot)) {
                return slot;
            }
        }
        return null;
    }

    public static Integer firstFreeSlot(boolean[] used) {
        for (int slot = 0; slot < used.length; slot++) {
            if (!used[slot]) {
                return slot;
            }
        }
        return null;
    }

    /** The first slot free after looking at all active destinations' current positions. */
    public static Integer nextFreeSlot(List<Destination> destinations) {
        Set<Integer> used = new HashSet<>();
        for (Destination destination : sortedById(destinations)) {
            if (destination.isActive() && isValidSlot(destination.getPosition())) {
                used.add(destination.getPosition());
            }
        }
        return firstFreeSlot(used);
    }

    /**
     * Plans the startup backfill. Active destinations with a null/invalid position, or a duplicate
     * of an already-claimed slot, get the first free slot in id order. At most four assignments are
     * produced. Valid unique positions are left untouched.
     *
     * @return destination id -> slot, in assignment order
     */
    public static Map<Integer, Integer> planBackfill(List<Destination> destinations) {
        boolean[] used = new boolean[RadialMenuConfig.SLOT_COUNT];
        List<Destination> pending = new ArrayList<>();
        for (Destination destination : sortedById(destinations)) {
            if (!destination.isActive()) {
                continue;
            }
            Integer position = destination.getPosition();
            if (isValidSlot(position) && !used[position]) {
                used[position] = true;
            } else {
                pending.add(destination);
            }
        }

        Map<Integer, Integer> assignments = new LinkedHashMap<>();
        for (Destination destination : pending) {
            Integer slot = firstFreeSlot(used);
            if (slot == null) {
                break;
            }
            used[slot] = true;
            assignments.put(destination.getId(), slot);
        }
        return assignments;
    }

    /**
     * Finds a different destination that already owns the requested slot. Used to implement the
     * "take over a taken slot" rule.
     */
    public static Optional<Destination> findPositionConflict(List<Destination> destinations,
                                                              int destinationId,
                                                              Integer requestedPosition) {
        if (!isValidSlot(requestedPosition)) {
            return Optional.empty();
        }
        return sortedById(destinations).stream()
                .filter(destination -> destination.getId() != destinationId)
                .filter(destination -> requestedPosition.equals(destination.getPosition()))
                .findFirst();
    }

    public static String slotLabel(Integer position) {
        return isValidSlot(position) ? RadialMenuConfig.positionName(position) : "None";
    }

    public static List<Destination> sortedById(List<Destination> destinations) {
        List<Destination> sorted = new ArrayList<>(destinations);
        sorted.sort(Comparator.comparingInt(Destination::getId));
        return sorted;
    }
}
