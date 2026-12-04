package com.radialorganizer.radial;

import javafx.animation.FadeTransition;
import javafx.animation.Interpolator;
import javafx.animation.ParallelTransition;
import javafx.animation.ScaleTransition;
import javafx.beans.value.ChangeListener;
import javafx.event.Event;
import javafx.event.EventHandler;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.input.ContextMenuEvent;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.input.ScrollEvent;
import javafx.scene.layout.StackPane;
import javafx.stage.Window;
import javafx.util.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.function.Consumer;

/**
 * Owns radial-menu input and state: opening, highlighting, confirming and cancelling.
 *
 * <p>While the menu is open a scene-level event filter captures every key and mouse event, so the
 * photo grid and toolbar never see arrow keys, Enter, Space, clicks or the wheel. The filters are
 * removed as soon as the menu closes.</p>
 */
public class RadialMenuController {
    private static final Logger log = LoggerFactory.getLogger(RadialMenuController.class);

    private StackPane overlay;
    private Scene scene;
    private Window window;
    private RadialMenu menu;
    private RadialMenu closingMenu;
    private FadeTransition closeTransition;
    private ParallelTransition openTransition;
    private Node previousFocus;
    private boolean open;
    private boolean confirmOnKey;
    private Consumer<RadialSlot> onChosen;
    private Runnable onCancelled;
    private double centerSceneX;
    private double centerSceneY;
    private double lastMouseSceneX;
    private double lastMouseSceneY;

    private final EventHandler<KeyEvent> keyPressedFilter = this::handleKeyPressed;
    private final EventHandler<KeyEvent> keyConsumeFilter = Event::consume;
    private final EventHandler<MouseEvent> mouseMoveFilter = this::handleMouseMove;
    private final EventHandler<MouseEvent> mousePressedFilter = this::handleMousePressed;
    private final EventHandler<MouseEvent> mouseConsumeFilter = Event::consume;
    private final EventHandler<ScrollEvent> scrollFilter = Event::consume;
    private final EventHandler<ContextMenuEvent> contextMenuFilter = Event::consume;
    private final ChangeListener<Boolean> windowFocusListener =
            (observable, wasFocused, isFocused) -> {
                if (open && !isFocused) {
                    cancel();
                }
            };
    private final ChangeListener<Number> windowSizeListener =
            (observable, oldValue, newValue) -> {
                if (open) {
                    cancel();
                }
            };

    public void setOverlay(StackPane overlay) {
        this.overlay = overlay;
    }

    public boolean isOpen() {
        return open;
    }

    /**
     * Opens the menu centred on a scene-space pointer location. Returns false when the overlay is
     * not attached to a scene.
     */
    public boolean open(double pointerSceneX, double pointerSceneY, List<RadialSlot> slots,
                        int photoCount, boolean confirmOnKey,
                        Consumer<RadialSlot> onChosen, Runnable onCancelled) {
        if (overlay == null || overlay.getScene() == null) {
            log.warn("Cannot open radial menu: overlay is not attached to a scene");
            return false;
        }
        if (open) {
            cancel();
        }
        removeClosingMenuImmediately();

        scene = overlay.getScene();
        window = scene.getWindow();
        this.onChosen = onChosen;
        this.onCancelled = onCancelled;
        this.confirmOnKey = confirmOnKey;
        previousFocus = scene.getFocusOwner();

        double overlaySceneX = overlay.localToScene(0, 0).getX();
        double overlaySceneY = overlay.localToScene(0, 0).getY();
        double width = overlay.getWidth() > 0 ? overlay.getWidth() : scene.getWidth();
        double height = overlay.getHeight() > 0 ? overlay.getHeight() : scene.getHeight();
        RadialGeometry.Center center = RadialGeometry.clampCenter(
                pointerSceneX - overlaySceneX,
                pointerSceneY - overlaySceneY,
                width,
                height);

        menu = new RadialMenu(slots, photoCount);
        menu.setOnDestinationChosen(this::handleDestinationChosen);
        menu.setOnCancelled(this::handleCancelled);
        menu.setManaged(false);
        menu.relocate(
                center.x() - RadialMenuConfig.OUTER_RADIUS,
                center.y() - RadialMenuConfig.OUTER_RADIUS);
        overlay.getChildren().add(menu);

        centerSceneX = overlaySceneX + center.x();
        centerSceneY = overlaySceneY + center.y();
        lastMouseSceneX = pointerSceneX;
        lastMouseSceneY = pointerSceneY;

        open = true;
        installInputFilters();
        installWindowListeners();
        playOpenAnimation();

        log.debug("Radial menu opened at scene ({}, {}) for {} photo(s)",
                String.format("%.1f", pointerSceneX), String.format("%.1f", pointerSceneY), photoCount);
        return true;
    }

    public void cancel() {
        if (!open) {
            return;
        }
        log.debug("Radial menu cancelled");
        RadialMenu closed = detachMenu();
        if (closed != null) {
            closed.fireCancelled();
        } else if (onCancelled != null) {
            onCancelled.run();
        }
    }

    private void handleDestinationChosen(RadialSlot slot) {
        if (onChosen != null) {
            onChosen.accept(slot);
        }
    }

    private void handleCancelled() {
        if (onCancelled != null) {
            onCancelled.run();
        }
    }

    private void confirm(int position) {
        if (!open || menu == null) {
            return;
        }
        RadialSlot slot = menu.getSlot(position);
        if (slot == null || !slot.enabled()) {
            return;
        }
        log.debug("Radial menu confirmed position {} ('{}')", position, slot.label());
        RadialMenu closed = detachMenu();
        if (closed != null) {
            closed.fireDestinationChosen(slot);
        } else if (onChosen != null) {
            onChosen.accept(slot);
        }
    }

    private RadialMenu detachMenu() {
        open = false;
        if (openTransition != null) {
            openTransition.stop();
            openTransition = null;
        }
        removeInputFilters();
        removeWindowListeners();

        RadialMenu closed = menu;
        menu = null;
        if (closed != null) {
            closed.setMouseTransparent(true);
            closingMenu = closed;
            closeTransition = new FadeTransition(
                    Duration.millis(RadialMenuConfig.CLOSE_ANIMATION_MS), closed);
            closeTransition.setFromValue(closed.getOpacity());
            closeTransition.setToValue(0);
            closeTransition.setInterpolator(Interpolator.EASE_IN);
            closeTransition.setOnFinished(event -> {
                if (overlay != null) {
                    overlay.getChildren().remove(closed);
                }
                if (closingMenu == closed) {
                    closingMenu = null;
                    closeTransition = null;
                }
            });
            closeTransition.play();
        }

        restoreFocus();
        scene = null;
        window = null;
        return closed;
    }

    private void removeClosingMenuImmediately() {
        if (closeTransition != null) {
            closeTransition.stop();
            closeTransition = null;
        }
        if (closingMenu != null) {
            if (overlay != null) {
                overlay.getChildren().remove(closingMenu);
            }
            closingMenu = null;
        }
    }

    private void restoreFocus() {
        Node focus = previousFocus;
        previousFocus = null;
        Scene currentScene = scene;
        if (focus != null && currentScene != null && focus.getScene() == currentScene) {
            focus.requestFocus();
        }
    }

    private void installInputFilters() {
        scene.addEventFilter(KeyEvent.KEY_PRESSED, keyPressedFilter);
        scene.addEventFilter(KeyEvent.KEY_RELEASED, keyConsumeFilter);
        scene.addEventFilter(KeyEvent.KEY_TYPED, keyConsumeFilter);
        scene.addEventFilter(MouseEvent.MOUSE_MOVED, mouseMoveFilter);
        scene.addEventFilter(MouseEvent.MOUSE_DRAGGED, mouseMoveFilter);
        scene.addEventFilter(MouseEvent.MOUSE_PRESSED, mousePressedFilter);
        scene.addEventFilter(MouseEvent.MOUSE_RELEASED, mouseConsumeFilter);
        scene.addEventFilter(MouseEvent.MOUSE_CLICKED, mouseConsumeFilter);
        scene.addEventFilter(ScrollEvent.SCROLL, scrollFilter);
        scene.addEventFilter(ContextMenuEvent.CONTEXT_MENU_REQUESTED, contextMenuFilter);
    }

    private void removeInputFilters() {
        if (scene == null) {
            return;
        }
        scene.removeEventFilter(KeyEvent.KEY_PRESSED, keyPressedFilter);
        scene.removeEventFilter(KeyEvent.KEY_RELEASED, keyConsumeFilter);
        scene.removeEventFilter(KeyEvent.KEY_TYPED, keyConsumeFilter);
        scene.removeEventFilter(MouseEvent.MOUSE_MOVED, mouseMoveFilter);
        scene.removeEventFilter(MouseEvent.MOUSE_DRAGGED, mouseMoveFilter);
        scene.removeEventFilter(MouseEvent.MOUSE_PRESSED, mousePressedFilter);
        scene.removeEventFilter(MouseEvent.MOUSE_RELEASED, mouseConsumeFilter);
        scene.removeEventFilter(MouseEvent.MOUSE_CLICKED, mouseConsumeFilter);
        scene.removeEventFilter(ScrollEvent.SCROLL, scrollFilter);
        scene.removeEventFilter(ContextMenuEvent.CONTEXT_MENU_REQUESTED, contextMenuFilter);
    }

    private void installWindowListeners() {
        if (window != null) {
            window.focusedProperty().addListener(windowFocusListener);
            window.widthProperty().addListener(windowSizeListener);
            window.heightProperty().addListener(windowSizeListener);
        }
    }

    private void removeWindowListeners() {
        if (window != null) {
            window.focusedProperty().removeListener(windowFocusListener);
            window.widthProperty().removeListener(windowSizeListener);
            window.heightProperty().removeListener(windowSizeListener);
        }
    }

    private void playOpenAnimation() {
        FadeTransition fade = new FadeTransition(
                Duration.millis(RadialMenuConfig.OPEN_ANIMATION_MS), menu);
        fade.setFromValue(0);
        fade.setToValue(1);
        fade.setInterpolator(Interpolator.EASE_OUT);

        ScaleTransition scale = new ScaleTransition(
                Duration.millis(RadialMenuConfig.OPEN_ANIMATION_MS), menu);
        scale.setFromX(RadialMenuConfig.OPEN_START_SCALE);
        scale.setFromY(RadialMenuConfig.OPEN_START_SCALE);
        scale.setToX(1);
        scale.setToY(1);
        scale.setInterpolator(Interpolator.EASE_OUT);

        menu.setOpacity(0);
        menu.setScaleX(RadialMenuConfig.OPEN_START_SCALE);
        menu.setScaleY(RadialMenuConfig.OPEN_START_SCALE);
        openTransition = new ParallelTransition(fade, scale);
        openTransition.setOnFinished(event -> openTransition = null);
        openTransition.play();
    }

    private void handleKeyPressed(KeyEvent event) {
        if (!open || menu == null) {
            return;
        }
        KeyCode code = event.getCode();
        if (code == KeyCode.ESCAPE) {
            event.consume();
            cancel();
            return;
        }
        if (code == KeyCode.ENTER) {
            int highlighted = menu.getHighlightedPosition();
            if (highlighted != RadialGeometry.NO_POSITION) {
                confirm(highlighted);
            }
            event.consume();
            return;
        }

        Integer position = RadialGeometry.positionForKeyCode(code == null ? null : code.name());
        if (position != null) {
            RadialSlot slot = menu.getSlot(position);
            if (slot != null && slot.enabled()) {
                if (confirmOnKey) {
                    confirm(position);
                } else {
                    menu.setHighlighted(position, true);
                }
            }
        }
        event.consume();
    }

    private void handleMouseMove(MouseEvent event) {
        if (!open || menu == null) {
            return;
        }
        double moved = RadialGeometry.distance(
                lastMouseSceneX, lastMouseSceneY, event.getSceneX(), event.getSceneY());
        if (moved < RadialMenuConfig.MOUSE_JITTER_PX) {
            event.consume();
            return;
        }
        lastMouseSceneX = event.getSceneX();
        lastMouseSceneY = event.getSceneY();
        int position = RadialGeometry.hitTest(
                event.getSceneX() - centerSceneX,
                event.getSceneY() - centerSceneY);
        menu.setHighlighted(position, true);
        event.consume();
    }

    private void handleMousePressed(MouseEvent event) {
        if (!open || menu == null) {
            return;
        }
        if (event.getButton() == MouseButton.SECONDARY) {
            event.consume();
            cancel();
            return;
        }
        if (event.getButton() == MouseButton.PRIMARY) {
            int position = RadialGeometry.hitTest(
                    event.getSceneX() - centerSceneX,
                    event.getSceneY() - centerSceneY);
            if (position != RadialGeometry.NO_POSITION
                    && position == menu.getHighlightedPosition()) {
                confirm(position);
            } else {
                cancel();
            }
        }
        event.consume();
    }
}
