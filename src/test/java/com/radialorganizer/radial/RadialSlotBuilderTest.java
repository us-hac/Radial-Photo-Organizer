package com.radialorganizer.radial;

import com.radialorganizer.model.Destination;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RadialSlotBuilderTest {

    private static Destination destination(int id, String name, Integer position, boolean active) {
        return new Destination(id, name, "C:\\photos\\" + name, null, position, null, active);
    }

    @Test
    void alwaysBuildsFourSlotsAndLeavesMissingPositionsEmpty() {
        List<RadialSlot> slots = RadialSlotBuilder.build(List.of(
                destination(1, "Keepers", 0, true),
                destination(2, "Archive", 2, true)));

        assertEquals(4, slots.size());
        assertTrue(slots.get(0).enabled());
        assertEquals("Keepers", slots.get(0).label());
        assertEquals("W / \u2191", slots.get(0).shortcut());

        assertFalse(slots.get(1).enabled());
        assertEquals("Empty", slots.get(1).label());
        assertEquals("", slots.get(1).shortcut());

        assertTrue(slots.get(2).enabled());
        assertEquals("Archive", slots.get(2).label());
        assertEquals("S / \u2193", slots.get(2).shortcut());

        assertFalse(slots.get(3).enabled());
    }

    @Test
    void moreThanFourDestinationsShowsOnlyTheFourValidUniquePositions() {
        List<RadialSlot> slots = RadialSlotBuilder.build(List.of(
                destination(1, "One", 0, true),
                destination(2, "Two", 1, true),
                destination(3, "Three", 2, true),
                destination(4, "Four", 3, true),
                destination(5, "Duplicate", 0, true),
                destination(6, "Beyond", 99, true)));

        assertEquals(4, slots.stream().filter(RadialSlot::enabled).count());
        assertEquals("One", slots.get(0).label());
        assertEquals("Two", slots.get(1).label());
        assertEquals("Three", slots.get(2).label());
        assertEquals("Four", slots.get(3).label());
    }

    @Test
    void inactiveDestinationsAreExcluded() {
        List<RadialSlot> slots = RadialSlotBuilder.build(List.of(
                destination(1, "Inactive", 0, false),
                destination(2, "Active", 1, true)));

        assertFalse(slots.get(0).enabled());
        assertTrue(slots.get(1).enabled());
        assertEquals("Active", slots.get(1).label());
    }

    @Test
    void duplicateAndInvalidPositionsAreIgnoredWithLowestIdWinning() {
        List<RadialSlot> slots = RadialSlotBuilder.build(List.of(
                destination(9, "First", 1, true),
                destination(2, "Second", 1, true),
                destination(3, "NoSlot", null, true),
                destination(4, "BadSlot", 7, true)));

        assertTrue(slots.get(1).enabled());
        assertEquals("Second", slots.get(1).label(), "lowest id wins the duplicate slot");
        assertFalse(slots.get(0).enabled());
        assertFalse(slots.get(2).enabled());
        assertFalse(slots.get(3).enabled());
    }

    @Test
    void usesDisplayNamesNeverFolderPaths() {
        Destination destination = new Destination(
                1, "Display name", "C:\\photos\\folder-on-disk", null, 0, null, true);
        List<RadialSlot> slots = RadialSlotBuilder.build(List.of(destination));

        assertEquals("Display name", slots.get(0).label());
        assertFalse(slots.get(0).label().contains("folder-on-disk"));
    }

    @Test
    void displayNameFallsBackToPathFileNameOnlyWhenDisplayNameIsBlank() {
        Destination destination = new Destination(
                1, "   ", "C:\\photos\\folder-on-disk", null, 0, null, true);
        assertEquals("folder-on-disk", RadialSlotBuilder.displayName(destination));
        assertEquals("destination", RadialSlotBuilder.displayName(null));
    }
}
