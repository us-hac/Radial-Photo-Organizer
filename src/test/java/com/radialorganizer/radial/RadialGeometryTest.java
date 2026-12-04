package com.radialorganizer.radial;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RadialGeometryTest {

    private static final double MID_RADIUS = (RadialMenuConfig.INNER_RADIUS + RadialMenuConfig.OUTER_RADIUS) / 2;

    @Test
    void hitTestFindsAllFourDirections() {
        assertEquals(0, RadialGeometry.hitTest(0, -MID_RADIUS), "Top");
        assertEquals(1, RadialGeometry.hitTest(MID_RADIUS, 0), "Right");
        assertEquals(2, RadialGeometry.hitTest(0, MID_RADIUS), "Bottom");
        assertEquals(3, RadialGeometry.hitTest(-MID_RADIUS, 0), "Left");
    }

    @Test
    void centreAndInsideInnerRadiusAreADeadZone() {
        assertEquals(RadialGeometry.NO_POSITION, RadialGeometry.hitTest(0, 0));
        assertEquals(RadialGeometry.NO_POSITION,
                RadialGeometry.hitTest(0, -(RadialMenuConfig.INNER_RADIUS - 0.1)));
    }

    @Test
    void innerRadiusBoundaryIsSelectable() {
        assertEquals(0, RadialGeometry.hitTest(0, -RadialMenuConfig.INNER_RADIUS));
    }

    @Test
    void forgivenessMarginExtendsBeyondTheOuterRadius() {
        double insideMargin = RadialMenuConfig.OUTER_RADIUS + RadialMenuConfig.HIGHLIGHT_FORGIVENESS_PX - 0.1;
        double outsideMargin = RadialMenuConfig.OUTER_RADIUS + RadialMenuConfig.HIGHLIGHT_FORGIVENESS_PX + 0.1;
        assertEquals(0, RadialGeometry.hitTest(0, -insideMargin));
        assertEquals(RadialGeometry.NO_POSITION, RadialGeometry.hitTest(0, -outsideMargin));
    }

    @Test
    void pointsOutsideTheHighlightZoneAreNotHit() {
        assertEquals(RadialGeometry.NO_POSITION, RadialGeometry.hitTest(500, 0));
        assertEquals(RadialGeometry.NO_POSITION, RadialGeometry.hitTest(0, 500));
    }

    @Test
    void boundaryAnglesFollowTheDeterministicRule() {
        // A boundary belongs to the segment that starts there (clockwise / start-inclusive).
        assertEquals(2, RadialGeometry.positionForAngleDegrees(45), "45 belongs to Bottom");
        assertEquals(3, RadialGeometry.positionForAngleDegrees(135), "135 belongs to Left");
        assertEquals(0, RadialGeometry.positionForAngleDegrees(225), "225 belongs to Top");
        assertEquals(1, RadialGeometry.positionForAngleDegrees(315), "315 belongs to Right");
    }

    @Test
    void segmentCentresAndNormalisationAreCorrect() {
        assertEquals(1, RadialGeometry.positionForAngleDegrees(0));
        assertEquals(2, RadialGeometry.positionForAngleDegrees(90));
        assertEquals(3, RadialGeometry.positionForAngleDegrees(180));
        assertEquals(0, RadialGeometry.positionForAngleDegrees(270));
        assertEquals(1, RadialGeometry.positionForAngleDegrees(-45));
        assertEquals(0, RadialGeometry.positionForAngleDegrees(990));

        assertEquals(270, RadialGeometry.centerAngleDegrees(0));
        assertEquals(0, RadialGeometry.centerAngleDegrees(1));
        assertEquals(90, RadialGeometry.centerAngleDegrees(2));
        assertEquals(180, RadialGeometry.centerAngleDegrees(3));
    }

    @Test
    void segmentGapIsSmallerThanAQuarterTurn() {
        double extent = RadialGeometry.segmentExtentDegrees();
        assertEquals(90 - RadialGeometry.segmentGapDegrees(), extent, 1e-9);
        assertTrue(extent > 85 && extent < 90);
    }

    @Test
    void keyMappingUsesLettersAndArrowKeys() {
        assertEquals(0, RadialGeometry.positionForKeyCode("W"));
        assertEquals(0, RadialGeometry.positionForKeyCode("UP"));
        assertEquals(1, RadialGeometry.positionForKeyCode("D"));
        assertEquals(1, RadialGeometry.positionForKeyCode("RIGHT"));
        assertEquals(2, RadialGeometry.positionForKeyCode("S"));
        assertEquals(2, RadialGeometry.positionForKeyCode("DOWN"));
        assertEquals(3, RadialGeometry.positionForKeyCode("A"));
        assertEquals(3, RadialGeometry.positionForKeyCode("LEFT"));
        assertNull(RadialGeometry.positionForKeyCode("Q"));
        assertNull(RadialGeometry.positionForKeyCode(null));
    }

    @Test
    void clampsCentreNearCornersAndEdges() {
        assertEquals(new RadialGeometry.Center(130, 130),
                RadialGeometry.clampCenter(0, 0, 1000, 800));
        assertEquals(new RadialGeometry.Center(870, 670),
                RadialGeometry.clampCenter(1000, 800, 1000, 800));
        assertEquals(new RadialGeometry.Center(870, 130),
                RadialGeometry.clampCenter(2000, -50, 1000, 800));
        assertEquals(new RadialGeometry.Center(500, 130),
                RadialGeometry.clampCenter(500, 0, 1000, 800));
        assertEquals(new RadialGeometry.Center(130, 400),
                RadialGeometry.clampCenter(0, 400, 1000, 800));
    }

    @Test
    void centresTheRingWhenWindowIsSmallerThanTheDonut() {
        assertEquals(new RadialGeometry.Center(100, 50),
                RadialGeometry.clampCenter(0, 0, 200, 100));
        assertEquals(new RadialGeometry.Center(130, 130),
                RadialGeometry.clampCenter(0, 0, 260, 260));
    }
}
