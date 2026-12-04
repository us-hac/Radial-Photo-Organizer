package com.radialorganizer.radial;

import java.util.Objects;

/**
 * A single destination slot shown by the radial menu. Pure data; the view never reaches into the
 * database or sorting code.
 */
public record RadialSlot(int position, String label, String shortcut, boolean enabled) {
    public RadialSlot {
        if (!RadialMenuConfig.isValidPosition(position)) {
            throw new IllegalArgumentException("Invalid radial position: " + position);
        }
        label = Objects.requireNonNullElse(label, "");
        shortcut = Objects.requireNonNullElse(shortcut, "");
    }

    public static RadialSlot of(int position, String label) {
        return new RadialSlot(position, label, RadialMenuConfig.shortcutHint(position), true);
    }

    public static RadialSlot empty(int position) {
        return new RadialSlot(position, RadialMenuConfig.EMPTY_LABEL, "", false);
    }
}
