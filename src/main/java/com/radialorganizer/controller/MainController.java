package com.radialorganizer.controller;

import com.radialorganizer.ui.ToastManager;
import javafx.event.Event;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.input.ContextMenuEvent;
import javafx.scene.layout.StackPane;
import javafx.util.Callback;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URL;
import java.util.HashMap;
import java.util.Map;

public class MainController {
    private static final Logger log = LoggerFactory.getLogger(MainController.class);

    @FXML private StackPane rootStack;
    @FXML private StackPane contentArea;
    @FXML private Button dashboardNav;
    @FXML private Button photoNav;
    @FXML private Button destinationNav;
    @FXML private Button historyNav;
    @FXML private Button shortcutNav;
    @FXML private Button appearanceNav;
    @FXML private Button settingsNav;

    private final Callback<Class<?>, Object> controllerFactory;
    private final Map<Button, Parent> cache = new HashMap<>();

    private DashboardController dashboardController;
    private PhotoController photoController;
    private ToastManager toastManager;

    public MainController(Callback<Class<?>, Object> controllerFactory) {
        this.controllerFactory = controllerFactory;
    }

    @FXML
    private void initialize() {
        toastManager = new ToastManager(rootStack);
        // The app draws its own radial menu instead of the native JavaFX/Windows context menu.
        rootStack.addEventFilter(ContextMenuEvent.CONTEXT_MENU_REQUESTED, Event::consume);
        showDashboard();
    }

    public ToastManager getToastManager() {
        return toastManager;
    }

    @FXML
    private void showDashboard() {
        setActive(dashboardNav);
        try {
            if (!cache.containsKey(dashboardNav)) {
                FXMLLoader loader = loader("/fxml/dashboard.fxml");
                Parent view = loader.load();
                dashboardController = loader.getController();
                if (photoController != null) {
                    dashboardController.setCurrentSourceFolder(photoController.getCurrentSourceFolder());
                }
                cache.put(dashboardNav, view);
            } else if (dashboardController != null) {
                dashboardController.refresh();
                if (photoController != null) {
                    dashboardController.setCurrentSourceFolder(photoController.getCurrentSourceFolder());
                }
            }
            contentArea.getChildren().setAll(cache.get(dashboardNav));
        } catch (Exception e) {
            log.error("Unable to open Dashboard", e);
            showError("Unable to open Dashboard", e);
        }
    }

    @FXML
    private void showPhotoOrganizer() {
        setActive(photoNav);
        try {
            if (!cache.containsKey(photoNav)) {
                FXMLLoader loader = loader("/fxml/photo.fxml");
                Parent view = loader.load();
                photoController = loader.getController();
                photoController.setOverlay(rootStack);
                photoController.setToastManager(toastManager);
                photoController.setOnSourceFolderChanged(folder -> {
                    if (dashboardController != null) {
                        dashboardController.setCurrentSourceFolder(folder);
                    }
                });
                photoController.setOnSortingChanged(() -> {
                    if (dashboardController != null) {
                        dashboardController.refresh();
                    }
                });
                cache.put(photoNav, view);
            }
            contentArea.getChildren().setAll(cache.get(photoNav));
        } catch (Exception e) {
            log.error("Unable to open Photo Organizer", e);
            showError("Unable to open Photo Organizer", e);
        }
    }

    @FXML
    private void showDestinations() {
        setActive(destinationNav);
        try {
            if (!cache.containsKey(destinationNav)) {
                FXMLLoader loader = loader("/fxml/destination.fxml");
                Parent view = loader.load();
                DestinationController controller = loader.getController();
                controller.setToastManager(toastManager);
                controller.setOnDestinationsChanged(() -> {
                    if (dashboardController != null) {
                        dashboardController.refresh();
                    }
                    if (photoController != null) {
                        photoController.refreshDestinations();
                    }
                });
                cache.put(destinationNav, view);
            }
            contentArea.getChildren().setAll(cache.get(destinationNav));
        } catch (Exception e) {
            log.error("Unable to open Destination Folders", e);
            showError("Unable to open Destination Folders", e);
        }
    }

    @FXML
    private void showHistory() { showPlaceholder(historyNav, "Sorting History"); }
    @FXML
    private void showShortcuts() { showPlaceholder(shortcutNav, "Shortcut Manager"); }
    @FXML
    private void showAppearance() { showPlaceholder(appearanceNav, "Appearance"); }
    @FXML
    private void showSettings() { showPlaceholder(settingsNav, "Settings"); }

    private void showPlaceholder(Button nav, String title) {
        setActive(nav);
        try {
            if (!cache.containsKey(nav)) {
                FXMLLoader loader = loader("/fxml/placeholder.fxml");
                Parent view = loader.load();
                PlaceholderController controller = loader.getController();
                controller.setTitle(title);
                controller.setMessage("Coming in a later milestone.");
                cache.put(nav, view);
            }
            contentArea.getChildren().setAll(cache.get(nav));
        } catch (Exception e) {
            log.error("Unable to open {}", title, e);
            showError("Unable to open " + title, e);
        }
    }

    private FXMLLoader loader(String fxmlPath) {
        URL resource = getClass().getResource(fxmlPath);
        if (resource == null) {
            throw new IllegalStateException("Missing FXML resource: " + fxmlPath);
        }
        FXMLLoader loader = new FXMLLoader(resource);
        loader.setControllerFactory(controllerFactory);
        return loader;
    }

    private void setActive(Button active) {
        Button[] buttons = {dashboardNav, photoNav, destinationNav, historyNav, shortcutNav, appearanceNav, settingsNav};
        for (Button b : buttons) {
            b.getStyleClass().remove("active");
        }
        if (!active.getStyleClass().contains("active")) {
            active.getStyleClass().add("active");
        }
    }

    private void showError(String header, Exception e) {
        // Navigation errors are non-fatal; show non-blocking toast with Details.
        if (toastManager != null) {
            toastManager.showError(header, () -> {
                Alert alert = new Alert(Alert.AlertType.ERROR);
                alert.setTitle("Error Details");
                alert.setHeaderText(header);
                alert.setContentText("The page could not be loaded. Please try again.\n\n" + (e == null ? "" : e.getMessage()));
                alert.setResizable(true);
                alert.showAndWait();
            });
        } else {
            Alert alert = new Alert(Alert.AlertType.ERROR);
            alert.setTitle("Navigation Error");
            alert.setHeaderText(header);
            alert.setContentText("The page could not be loaded. Please try again.");
            alert.showAndWait();
        }
    }
}
