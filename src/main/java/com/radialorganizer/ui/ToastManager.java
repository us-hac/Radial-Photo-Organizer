package com.radialorganizer.ui;

import javafx.animation.FadeTransition;
import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.util.Duration;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Objects;

/**
 * UI-only toast manager. Must be created/used on the JavaFX Application Thread.
 * Services/background tasks report results; controllers call this on FX thread.
 */
public class ToastManager {
    public enum Type { SUCCESS, WARNING, ERROR }

    private static final int MAX_VISIBLE = 3;
    private static final Duration FADE = Duration.millis(150);

    private final VBox container;
    private final Deque<Toast> toasts = new ArrayDeque<>();
    private Toast lastSuccessToast;

    public ToastManager(StackPane overlayRoot) {
        Objects.requireNonNull(overlayRoot, "overlayRoot");
        container = new VBox(8);
        container.setAlignment(Pos.BOTTOM_RIGHT);
        // Keep clear of bottom navigation/move controls.
        container.setPadding(new Insets(0, 24, 88, 0));
        container.setFillWidth(false);
        container.setPickOnBounds(false);
        container.setMaxWidth(420);
        StackPane.setAlignment(container, Pos.BOTTOM_RIGHT);
        overlayRoot.getChildren().add(container);
    }

    public void showSuccess(String message) {
        showSuccess(message, Duration.seconds(2));
    }

    public void showSuccess(String message, Duration duration) {
        runFx(() -> {
            if (lastSuccessToast != null && lastSuccessToast.isVisible()) {
                lastSuccessToast.update(message, Type.SUCCESS, duration, null);
                return;
            }
            Toast toast = createAndShow(message, Type.SUCCESS, duration, null);
            lastSuccessToast = toast;
        });
    }

    public void showWarning(String message) {
        showWarning(message, Duration.seconds(4));
    }

    public void showWarning(String message, Duration duration) {
        runFx(() -> createAndShow(message, Type.WARNING, duration, null));
    }

    public void showError(String message, Runnable detailsAction) {
        runFx(() -> createAndShow(message, Type.ERROR, null, detailsAction));
    }

    public void showInfo(String message, Duration duration, String actionText, Runnable action) {
        runFx(() -> {
            Toast toast = createAndShow(message, Type.SUCCESS, duration, null);
            if (actionText != null && action != null) {
                toast.addAction(actionText, action);
            }
        });
    }

    private Toast createAndShow(String message, Type type, Duration autoDismiss, Runnable detailsAction) {
        enforceLimit();
        Toast toast = new Toast(message, type, autoDismiss, detailsAction, this::removeToast);
        toasts.addLast(toast);
        container.getChildren().add(toast.node); // VBox bottom-right stacks upward
        toast.show();
        return toast;
    }

    private void enforceLimit() {
        while (toasts.size() >= MAX_VISIBLE) {
            Toast oldest = toasts.peekFirst();
            if (oldest == null) break;
            oldest.dismissNow();
        }
    }

    private void removeToast(Toast toast) {
        toasts.remove(toast);
        container.getChildren().remove(toast.node);
        if (toast == lastSuccessToast) {
            lastSuccessToast = null;
        }
    }

    private void runFx(Runnable r) {
        if (Platform.isFxApplicationThread()) {
            r.run();
        } else {
            Platform.runLater(r);
        }
    }

    private static final class Toast {
        private final HBox node = new HBox(10);
        private final Label messageLabel = new Label();
        private final HBox actions = new HBox(8);
        private final Button closeBtn = new Button("\u2715");
        private final FadeTransition fadeIn = new FadeTransition(FADE);
        private final FadeTransition fadeOut = new FadeTransition(FADE);
        private PauseTransition autoHide;
        private final java.util.function.Consumer<Toast> onRemove;
        private boolean visible = true;

        Toast(String message, Type type, Duration autoDismiss, Runnable detailsAction, java.util.function.Consumer<Toast> onRemove) {
            this.onRemove = onRemove;
            node.getStyleClass().addAll("toast", typeStyle(type));
            node.setAlignment(Pos.CENTER_LEFT);
            node.setPadding(new Insets(10, 10, 10, 12));
            node.setMaxWidth(400);
            node.setFillHeight(true);
            node.setPickOnBounds(true);

            messageLabel.setText(message);
            messageLabel.setWrapText(true);
            messageLabel.getStyleClass().add("toast-message");
            messageLabel.setMaxWidth(300);

            Region spacer = new Region();
            HBox.setHgrow(spacer, Priority.ALWAYS);
            actions.setAlignment(Pos.CENTER_RIGHT);
            actions.getStyleClass().add("toast-actions");

            if (detailsAction != null) {
                Hyperlink details = new Hyperlink("Details");
                details.getStyleClass().add("toast-link");
                details.setOnAction(e -> detailsAction.run());
                details.setFocusTraversable(false);
                actions.getChildren().add(details);
            }

            closeBtn.getStyleClass().add("toast-close");
            closeBtn.setFocusTraversable(false);
            closeBtn.setOnAction(e -> dismiss());
            actions.getChildren().add(closeBtn);

            node.getChildren().addAll(messageLabel, spacer, actions);
            node.setOpacity(0);

            fadeIn.setNode(node);
            fadeIn.setFromValue(0);
            fadeIn.setToValue(1);
            fadeOut.setNode(node);
            fadeOut.setFromValue(1);
            fadeOut.setToValue(0);
            fadeOut.setOnFinished(e -> {
                visible = false;
                onRemove.accept(this);
            });

            scheduleAutoDismiss(autoDismiss);
        }

        void show() {
            fadeIn.playFromStart();
        }

        void update(String message, Type type, Duration autoDismiss, Runnable detailsAction) {
            messageLabel.setText(message);
            node.getStyleClass().removeAll("toast-success", "toast-warning", "toast-error");
            node.getStyleClass().add(typeStyle(type));
            if (detailsAction != null && actions.getChildren().stream().noneMatch(n -> n instanceof Hyperlink)) {
                Hyperlink details = new Hyperlink("Details");
                details.getStyleClass().add("toast-link");
                details.setOnAction(e -> detailsAction.run());
                details.setFocusTraversable(false);
                actions.getChildren().add(0, details);
            }
            scheduleAutoDismiss(autoDismiss);
            node.setOpacity(1);
        }

        void addAction(String text, Runnable action) {
            Hyperlink link = new Hyperlink(text);
            link.getStyleClass().add("toast-link");
            link.setFocusTraversable(false);
            link.setOnAction(e -> action.run());
            actions.getChildren().add(0, link);
        }

        void scheduleAutoDismiss(Duration autoDismiss) {
            if (autoHide != null) {
                autoHide.stop();
                autoHide = null;
            }
            if (autoDismiss != null) {
                autoHide = new PauseTransition(autoDismiss);
                autoHide.setOnFinished(e -> dismiss());
                autoHide.playFromStart();
            }
        }

        boolean isVisible() { return visible; }

        void dismiss() {
            if (!visible) return;
            if (autoHide != null) autoHide.stop();
            fadeIn.stop();
            fadeOut.playFromStart();
        }

        void dismissNow() {
            if (!visible) return;
            if (autoHide != null) autoHide.stop();
            fadeIn.stop();
            fadeOut.stop();
            visible = false;
            onRemove.accept(this);
        }

        private static String typeStyle(Type type) {
            return switch (type) {
                case SUCCESS -> "toast-success";
                case WARNING -> "toast-warning";
                case ERROR -> "toast-error";
            };
        }
    }
}
