package com.radialorganizer.radial;

import javafx.animation.FadeTransition;
import javafx.animation.Interpolator;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.control.OverrunStyle;
import javafx.scene.layout.Pane;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.ArcTo;
import javafx.scene.shape.ClosePath;
import javafx.scene.shape.LineTo;
import javafx.scene.shape.MoveTo;
import javafx.scene.shape.Path;
import javafx.util.Duration;

/**
 * One donut segment: its shape, destination label, shortcut badge and highlight state. This class
 * is view-only and knows nothing about sorting or the database.
 */
public class RadialSegment extends Pane {
    private static final double LABEL_BOX_HEIGHT = 70;

    private final int position;
    private final RadialSlot slot;
    private final Label nameLabel;
    private final Label shortcutLabel;
    private final Path highlightPath;
    private FadeTransition highlightTransition;
    private boolean highlighted;

    public RadialSegment(RadialSlot slot) {
        this.position = slot.position();
        this.slot = slot;

        setPrefSize(RadialMenuConfig.MENU_DIAMETER, RadialMenuConfig.MENU_DIAMETER);
        setMinSize(RadialMenuConfig.MENU_DIAMETER, RadialMenuConfig.MENU_DIAMETER);
        setMaxSize(RadialMenuConfig.MENU_DIAMETER, RadialMenuConfig.MENU_DIAMETER);
        setPickOnBounds(false);
        setMouseTransparent(true);

        Path basePath = createSegmentPath();
        basePath.getStyleClass().add("radial-segment");
        if (!slot.enabled()) {
            basePath.getStyleClass().add("radial-segment-empty");
        }

        highlightPath = createSegmentPath();
        highlightPath.getStyleClass().add("radial-segment-highlight");
        highlightPath.setOpacity(0);
        highlightPath.setMouseTransparent(true);

        nameLabel = new Label(slot.label());
        nameLabel.getStyleClass().add("radial-segment-name");
        if (!slot.enabled()) {
            nameLabel.getStyleClass().add("radial-segment-name-empty");
        }
        nameLabel.setTextOverrun(OverrunStyle.ELLIPSIS);
        nameLabel.setMaxWidth(RadialMenuConfig.LABEL_MAX_WIDTH);
        nameLabel.setAlignment(Pos.CENTER);

        shortcutLabel = new Label(slot.shortcut());
        shortcutLabel.getStyleClass().add("radial-shortcut-badge");
        shortcutLabel.setVisible(slot.enabled());
        shortcutLabel.setManaged(slot.enabled());

        VBox text = new VBox(2, nameLabel, shortcutLabel);
        text.setAlignment(Pos.CENTER);
        text.setMaxWidth(RadialMenuConfig.LABEL_MAX_WIDTH);

        StackPane labelBox = new StackPane(text);
        labelBox.setManaged(false);
        labelBox.setPickOnBounds(false);
        labelBox.setPrefSize(RadialMenuConfig.LABEL_MAX_WIDTH, LABEL_BOX_HEIGHT);

        double angle = Math.toRadians(RadialGeometry.centerAngleDegrees(position));
        double centerX = RadialMenuConfig.OUTER_RADIUS;
        double centerY = RadialMenuConfig.OUTER_RADIUS;
        double labelX = centerX + Math.cos(angle) * RadialMenuConfig.LABEL_RADIUS;
        double labelY = centerY + Math.sin(angle) * RadialMenuConfig.LABEL_RADIUS;
        labelBox.resizeRelocate(
                labelX - RadialMenuConfig.LABEL_MAX_WIDTH / 2,
                labelY - LABEL_BOX_HEIGHT / 2,
                RadialMenuConfig.LABEL_MAX_WIDTH,
                LABEL_BOX_HEIGHT);

        getChildren().addAll(basePath, highlightPath, labelBox);
    }

    private Path createSegmentPath() {
        double center = RadialMenuConfig.OUTER_RADIUS;
        double start = Math.toRadians(RadialGeometry.segmentStartAngleDegrees(position));
        double end = Math.toRadians(RadialGeometry.segmentStartAngleDegrees(position)
                + RadialGeometry.segmentExtentDegrees());

        double outerStartX = pointX(center, RadialMenuConfig.OUTER_RADIUS, start);
        double outerStartY = pointY(center, RadialMenuConfig.OUTER_RADIUS, start);
        double outerEndX = pointX(center, RadialMenuConfig.OUTER_RADIUS, end);
        double outerEndY = pointY(center, RadialMenuConfig.OUTER_RADIUS, end);
        double innerEndX = pointX(center, RadialMenuConfig.INNER_RADIUS, end);
        double innerEndY = pointY(center, RadialMenuConfig.INNER_RADIUS, end);
        double innerStartX = pointX(center, RadialMenuConfig.INNER_RADIUS, start);
        double innerStartY = pointY(center, RadialMenuConfig.INNER_RADIUS, start);

        Path path = new Path();
        path.getElements().add(new MoveTo(outerStartX, outerStartY));
        // Sweep clockwise along the outer ring in screen coordinates (positive angles go
        // clockwise because JavaFX's Y axis points down).
        path.getElements().add(new ArcTo(RadialMenuConfig.OUTER_RADIUS, RadialMenuConfig.OUTER_RADIUS,
                0, outerEndX, outerEndY, false, true));
        path.getElements().add(new LineTo(innerEndX, innerEndY));
        path.getElements().add(new ArcTo(RadialMenuConfig.INNER_RADIUS, RadialMenuConfig.INNER_RADIUS,
                0, innerStartX, innerStartY, false, false));
        path.getElements().add(new ClosePath());
        return path;
    }

    private static double pointX(double center, double radius, double angleRadians) {
        return center + Math.cos(angleRadians) * radius;
    }

    private static double pointY(double center, double radius, double angleRadians) {
        return center + Math.sin(angleRadians) * radius;
    }

    public int getPosition() {
        return position;
    }

    public RadialSlot getSlot() {
        return slot;
    }

    public boolean isHighlighted() {
        return highlighted;
    }

    public void setHighlighted(boolean highlighted) {
        if (this.highlighted == highlighted) {
            return;
        }
        this.highlighted = highlighted;

        if (highlightTransition != null) {
            highlightTransition.stop();
        }
        highlightTransition = new FadeTransition(
                Duration.millis(RadialMenuConfig.HIGHLIGHT_ANIMATION_MS), highlightPath);
        highlightTransition.setFromValue(highlightPath.getOpacity());
        highlightTransition.setToValue(highlighted ? 1 : 0);
        highlightTransition.setInterpolator(Interpolator.EASE_BOTH);
        highlightTransition.play();

        if (highlighted) {
            if (!nameLabel.getStyleClass().contains("radial-segment-name-highlighted")) {
                nameLabel.getStyleClass().add("radial-segment-name-highlighted");
            }
        } else {
            nameLabel.getStyleClass().remove("radial-segment-name-highlighted");
        }
    }
}
