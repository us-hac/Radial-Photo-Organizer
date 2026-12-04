package com.radialorganizer.radial;

/**
 * Static configuration for the radial menu. Deliberately free of JavaFX imports so it can be
 * used by pure unit tests and by the (JavaFX-free) slot/position helpers.
 */
public final class RadialMenuConfig {
    private RadialMenuConfig() {
    }

    public static final int SLOT_COUNT = 4;

    /** Logical pixels, measured from the centre of the donut. */
    public static final double OUTER_RADIUS = 130;
    public static final double INNER_RADIUS = 48;

    /** Visual gap between neighbouring segments, in logical pixels at the outer radius. */
    public static final double SEGMENT_GAP_PX = 4;

    /** Extra radius beyond the outer ring that still counts as a segment hit. */
    public static final double HIGHLIGHT_FORGIVENESS_PX = 30;

    /** Pointer movement smaller than this is treated as jitter, not as a real hover. */
    public static final double MOUSE_JITTER_PX = 3;

    public static final double MENU_DIAMETER = OUTER_RADIUS * 2;
    public static final double LABEL_MAX_WIDTH = 76;
    public static final double LABEL_RADIUS = (INNER_RADIUS + OUTER_RADIUS) / 2;

    /** Menu open / close / highlight animation durations. */
    public static final int OPEN_ANIMATION_MS = 140;
    public static final int CLOSE_ANIMATION_MS = 100;
    public static final int HIGHLIGHT_ANIMATION_MS = 80;
    public static final double OPEN_START_SCALE = 0.85;

    /** The key that opens the menu. The Shortcut Manager will make this configurable later. */
    public static final String ACTIVATION_KEY = "SPACE";

    public static final String EMPTY_LABEL = "Empty";
    public static final String CANCEL_HINT = "Esc to cancel";
    public static final String NO_HIGHLIGHT_TEXT = "Choose a destination";

    /** Shortcut badge text, indexed by menu position (0 = Top, 1 = Right, 2 = Bottom, 3 = Left). */
    public static final String[] SHORTCUT_HINTS = {"W / \u2191", "D / \u2192", "S / \u2193", "A / \u2190"};
    public static final String[] POSITION_NAMES = {"Top", "Right", "Bottom", "Left"};

    public static String shortcutHint(int position) {
        return isValidPosition(position) ? SHORTCUT_HINTS[position] : "";
    }

    public static String positionName(int position) {
        return isValidPosition(position) ? POSITION_NAMES[position] : "None";
    }

    public static boolean isValidPosition(int position) {
        return position >= 0 && position < SLOT_COUNT;
    }
}
