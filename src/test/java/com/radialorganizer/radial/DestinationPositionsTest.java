package com.radialorganizer.radial;

import com.radialorganizer.model.Destination;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DestinationPositionsTest {

    private static Destination destination(int id, Integer position, boolean active) {
        return new Destination(id, "Destination " + id, "C:\\photos\\" + id,
                null, position, null, active);
    }

    @Test
    void findsTheFirstFreeSlot() {
        assertEquals(1, DestinationPositions.firstFreeSlot(Set.of(0, 2, 3)));
        assertEquals(3, DestinationPositions.firstFreeSlot(Set.of(0, 1, 2)));
        assertEquals(null, DestinationPositions.firstFreeSlot(Set.of(0, 1, 2, 3)));
    }

    @Test
    void nextFreeSlotForAddIgnoresInactiveDestinations() {
        List<Destination> destinations = List.of(
                destination(1, 0, true),
                destination(2, 1, false),
                destination(3, 3, true));
        assertEquals(1, DestinationPositions.nextFreeSlot(destinations));
    }

    @Test
    void backfillsNullAndInvalidPositionsInIdOrder() {
        List<Destination> destinations = List.of(
                destination(1, null, true),
                destination(2, 9, true),
                destination(3, 0, true));

        Map<Integer, Integer> assignments = DestinationPositions.planBackfill(destinations);

        assertEquals(Map.of(1, 1, 2, 2), assignments);
    }

    @Test
    void backfillResolvesDuplicatePositions() {
        List<Destination> destinations = List.of(
                destination(2, 2, true),
                destination(1, 2, true),
                destination(3, null, true));

        Map<Integer, Integer> assignments = DestinationPositions.planBackfill(destinations);

        // Lowest id keeps the valid slot; the other two get the first free slots in id order.
        assertEquals(Map.of(2, 0, 3, 1), assignments);
    }

    @Test
    void backfillOnlyTouchesActiveDestinations() {
        List<Destination> destinations = List.of(
                destination(1, null, false),
                destination(2, null, true));

        Map<Integer, Integer> assignments = DestinationPositions.planBackfill(destinations);

        assertEquals(Map.of(2, 0), assignments);
    }

    @Test
    void backfillAssignsAtMostFourSlots() {
        List<Destination> destinations = List.of(
                destination(1, null, true),
                destination(2, null, true),
                destination(3, null, true),
                destination(4, null, true),
                destination(5, null, true));

        Map<Integer, Integer> assignments = DestinationPositions.planBackfill(destinations);

        assertEquals(4, assignments.size());
        assertEquals(0, assignments.get(1));
        assertEquals(1, assignments.get(2));
        assertEquals(2, assignments.get(3));
        assertEquals(3, assignments.get(4));
        assertFalse(assignments.containsKey(5));
    }

    @Test
    void findsTheDestinationThatCurrentlyOwnsATakenSlot() {
        List<Destination> destinations = List.of(
                destination(1, 0, true),
                destination(2, 2, true),
                destination(3, null, true));

        Optional<Destination> conflict = DestinationPositions.findPositionConflict(destinations, 1, 2);
        assertTrue(conflict.isPresent());
        assertEquals(2, conflict.get().getId());

        assertTrue(DestinationPositions.findPositionConflict(destinations, 2, 2).isEmpty(),
                "the target itself is not a conflict");
        assertTrue(DestinationPositions.findPositionConflict(destinations, 1, null).isEmpty());
        assertTrue(DestinationPositions.findPositionConflict(destinations, 1, 7).isEmpty());
        assertTrue(DestinationPositions.findPositionConflict(destinations, 1, 3).isEmpty());
    }

    @Test
    void slotLabelsAndValidityAreDeterministic() {
        assertTrue(DestinationPositions.isValidSlot(0));
        assertTrue(DestinationPositions.isValidSlot(3));
        assertFalse(DestinationPositions.isValidSlot(null));
        assertFalse(DestinationPositions.isValidSlot(-1));
        assertFalse(DestinationPositions.isValidSlot(4));

        assertEquals("None", DestinationPositions.slotLabel(null));
        assertEquals("None", DestinationPositions.slotLabel(4));
        assertEquals("Top", DestinationPositions.slotLabel(0));
        assertEquals("Right", DestinationPositions.slotLabel(1));
        assertEquals("Bottom", DestinationPositions.slotLabel(2));
        assertEquals("Left", DestinationPositions.slotLabel(3));
    }
}
