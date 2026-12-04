package com.radialorganizer.radial;

/**
 * Pure radial-menu geometry. No JavaFX imports: everything here is plain Java math so it can be
 * unit tested without starting the JavaFX toolkit.
 *
 * <p>Angles use screen coordinates: 0 degrees points right, 90 degrees points down (JavaFX's Y
 * axis points down), 180 degrees left and 270 degrees up. Consequently the Top segment is centred
 * on 270 degrees.</p>
 */
public final class RadialGeometry {
    public static final int NO_POSITION = -1;

    private RadialGeometry() {
    }

    /**
     * Hit-tests a point given relative to the donut centre.
     *
     * @return slot 0..3 (Top, Right, Bottom, Left) or {@link #NO_POSITION} for the dead zone /
     * points beyond the forgiveness margin.
     */
    public static int hitTest(double dx, double dy) {
        double distance = Math.hypot(dx, dy);
        if (distance < RadialMenuConfig.INNER_RADIUS) {
            return NO_POSITION;
        }
        if (distance > RadialMenuConfig.OUTER_RADIUS + RadialMenuConfig.HIGHLIGHT_FORGIVENESS_PX) {
            return NO_POSITION;
        }
        return positionForAngleDegrees(Math.toDegrees(Math.atan2(dy, dx)));
    }

    /**
     * Maps an angle to a slot. Boundaries are deterministic: a boundary angle belongs to the
     * segment that starts there (45 = Bottom, 135 = Left, 225 = Top, 315 = Right).
     */
    public static int positionForAngleDegrees(double angleDegrees) {
        double angle = normalizeDegrees(angleDegrees);
        if (angle >= 315 || angle < 45) {
            return 1; // Right
        }
        if (angle < 135) {
            return 2; // Bottom
        }
        if (angle < 225) {
            return 3; // Left
        }
        return 0; // Top
    }

    /** Maps a JavaFX KeyCode name (W, A, S, D, UP, DOWN, LEFT, RIGHT) to a slot. */
    public static Integer positionForKeyCode(String codeName) {
        if (codeName == null) {
            return null;
        }
        return switch (codeName) {
            case "W", "UP" -> 0;
            case "D", "RIGHT" -> 1;
            case "S", "DOWN" -> 2;
            case "A", "LEFT" -> 3;
            default -> null;
        };
    }

    public static double centerAngleDegrees(int position) {
        return switch (position) {
            case 0 -> 270; // Top
            case 1 -> 0;   // Right
            case 2 -> 90;  // Bottom
            case 3 -> 180; // Left
            default -> throw new IllegalArgumentException("Invalid radial position: " + position);
        };
    }

    /** Angular size of the visual gap, derived from the configured pixel gap at the outer radius. */
    public static double segmentGapDegrees() {
        return Math.toDegrees(RadialMenuConfig.SEGMENT_GAP_PX / RadialMenuConfig.OUTER_RADIUS);
    }

    /** Sweep of one segment, excluding the visual gap. */
    public static double segmentExtentDegrees() {
        return 90 - segmentGapDegrees();
    }

    /** Start angle of the segment, moving clockwise in screen coordinates. */
    public static double segmentStartAngleDegrees(int position) {
        return centerAngleDegrees(position) - segmentExtentDegrees() / 2;
    }

    public static double normalizeDegrees(double angleDegrees) {
        double angle = angleDegrees % 360;
        return angle < 0 ? angle + 360 : angle;
    }

    /**
     * Clamps a donut centre so the whole ring stays inside the window. If the window is smaller
     * than the donut on an axis, centre the ring on that axis instead of pushing it offscreen.
     */
    public static Center clampCenter(double pointerX, double pointerY, double windowWidth, double windowHeight) {
        return new Center(
                clampAxis(pointerX, windowWidth, RadialMenuConfig.OUTER_RADIUS),
                clampAxis(pointerY, windowHeight, RadialMenuConfig.OUTER_RADIUS));
    }

    public static double clampAxis(double pointer, double windowLength, double radius) {
        if (windowLength <= radius * 2) {
            return windowLength / 2;
        }
        return Math.max(radius, Math.min(windowLength - radius, pointer));
    }

    public static double distance(double x1, double y1, double x2, double y2) {
        return Math.hypot(x2 - x1, y2 - y1);
    }

    public record Center(double x, double y) {
    }
}
