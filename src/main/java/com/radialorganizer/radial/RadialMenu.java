package com.radialorganizer.radial;

import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.control.OverrunStyle;
import javafx.scene.layout.Pane;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.text.TextAlignment;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * JavaFX view for the radial menu. It receives immutable slots and reports the final choice through
 * callbacks. It knows nothing about sorting, photos or the database.
 */
public class RadialMenu extends Pane {
    private static final double CENTER_SIZE = 88;

    private final List<RadialSlot> slots;
    private final List<RadialSegment> segments = new ArrayList<>();
    private final Label countLabel = new Label();
    private final Label destinationLabel = new Label();
    private final Label hintLabel = new Label(RadialMenuConfig.CANCEL_HINT);
    private int highlightedPosition = RadialGeometry.NO_POSITION;
    private Consumer<RadialSlot> onDestinationChosen;
    private Runnable onCancelled;

    public RadialMenu(List<RadialSlot> slots, int photoCount) {
        this.slots = List.copyOf(slots);
        if (this.slots.size() != RadialMenuConfig.SLOT_COUNT) {
            throw new IllegalArgumentException("Radial menu requires exactly "
                    + RadialMenuConfig.SLOT_COUNT + " slots");
        }

        setPrefSize(RadialMenuConfig.MENU_DIAMETER, RadialMenuConfig.MENU_DIAMETER);
        setMinSize(RadialMenuConfig.MENU_DIAMETER, RadialMenuConfig.MENU_DIAMETER);
        setMaxSize(RadialMenuConfig.MENU_DIAMETER, RadialMenuConfig.MENU_DIAMETER);
        setPickOnBounds(false);
        setFocusTraversable(false);
        getStyleClass().add("radial-menu");

        for (RadialSlot slot : this.slots) {
            RadialSegment segment = new RadialSegment(slot);
            segments.add(segment);
            getChildren().add(segment);
        }

        countLabel.getStyleClass().add("radial-center-count");
        countLabel.setAlignment(Pos.CENTER);
        setPhotoCount(photoCount);

        destinationLabel.getStyleClass().add("radial-center-name");
        destinationLabel.setMaxWidth(CENTER_SIZE - 8);
        destinationLabel.setWrapText(true);
        destinationLabel.setTextAlignment(TextAlignment.CENTER);
        destinationLabel.setAlignment(Pos.CENTER);
        destinationLabel.setTextOverrun(OverrunStyle.ELLIPSIS);
        destinationLabel.setText(RadialMenuConfig.NO_HIGHLIGHT_TEXT);

        hintLabel.getStyleClass().add("radial-center-hint");
        hintLabel.setAlignment(Pos.CENTER);

        VBox center = new VBox(3, countLabel, destinationLabel, hintLabel);
        center.setAlignment(Pos.CENTER);
        center.setFillWidth(true);
        center.setMaxWidth(CENTER_SIZE);

        StackPane centerBox = new StackPane(center);
        centerBox.setManaged(false);
        centerBox.setMouseTransparent(true);
        centerBox.setPickOnBounds(false);
        centerBox.resizeRelocate(
                RadialMenuConfig.OUTER_RADIUS - CENTER_SIZE / 2,
                RadialMenuConfig.OUTER_RADIUS - CENTER_SIZE / 2,
                CENTER_SIZE,
                CENTER_SIZE);
        getChildren().add(centerBox);
    }

    public void setPhotoCount(int photoCount) {
        countLabel.setText(photoCount == 1 ? "1 photo" : photoCount + " photos");
    }

    public void setOnDestinationChosen(Consumer<RadialSlot> onDestinationChosen) {
        this.onDestinationChosen = onDestinationChosen;
    }

    public void setOnCancelled(Runnable onCancelled) {
        this.onCancelled = onCancelled;
    }

    public int getHighlightedPosition() {
        return highlightedPosition;
    }

    public RadialSlot getSlot(int position) {
        if (!RadialMenuConfig.isValidPosition(position)) {
            return null;
        }
        return slots.get(position);
    }

    /**
     * Highlights a slot, or clears the highlight with {@link RadialGeometry#NO_POSITION}. Empty slots
     * can never be highlighted.
     */
    public void setHighlighted(int position, boolean animate) {
        int resolved = position;
        if (resolved != RadialGeometry.NO_POSITION) {
            RadialSlot slot = getSlot(resolved);
            if (slot == null || !slot.enabled()) {
                resolved = RadialGeometry.NO_POSITION;
            }
        }
        if (resolved == highlightedPosition) {
            return;
        }
        highlightedPosition = resolved;

        for (RadialSegment segment : segments) {
            segment.setHighlighted(segment.getPosition() == resolved);
        }

        if (resolved == RadialGeometry.NO_POSITION) {
            destinationLabel.setText(RadialMenuConfig.NO_HIGHLIGHT_TEXT);
        } else {
            destinationLabel.setText(slots.get(resolved).label());
        }
    }

    public boolean hasEnabledSlots() {
        return slots.stream().anyMatch(RadialSlot::enabled);
    }

    public void fireDestinationChosen() {
        RadialSlot slot = getSlot(highlightedPosition);
        if (slot != null && slot.enabled() && onDestinationChosen != null) {
            onDestinationChosen.accept(slot);
        }
    }

    public void fireDestinationChosen(RadialSlot slot) {
        Objects.requireNonNull(slot, "slot");
        if (slot.enabled() && onDestinationChosen != null) {
            onDestinationChosen.accept(slot);
        }
    }

    public void fireCancelled() {
        if (onCancelled != null) {
            onCancelled.run();
        }
    }
}
