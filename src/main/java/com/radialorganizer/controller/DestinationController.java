package com.radialorganizer.controller;

import com.radialorganizer.manager.FolderManager;
import com.radialorganizer.model.Destination;
import com.radialorganizer.radial.DestinationPositions;
import com.radialorganizer.radial.RadialSlotBuilder;
import com.radialorganizer.ui.ToastManager;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextInputDialog;
import javafx.stage.DirectoryChooser;
import javafx.stage.Window;

import java.io.File;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

public class DestinationController {
    private static final List<String> MENU_POSITIONS =
            List.of("None", "Top", "Right", "Bottom", "Left");

    @FXML private TableView<Destination> destinationTable;
    @FXML private TableColumn<Destination, String> nameColumn;
    @FXML private TableColumn<Destination, Integer> menuPositionColumn;
    @FXML private TableColumn<Destination, String> pathColumn;

    private final FolderManager folderManager;
    private final ObservableList<Destination> destinations = FXCollections.observableArrayList();
    private Runnable onDestinationsChanged;
    private ToastManager toastManager;

    public DestinationController(FolderManager folderManager) {
        this.folderManager = folderManager;
    }

    public void setToastManager(ToastManager toastManager) {
        this.toastManager = toastManager;
    }

    @FXML
    private void initialize() {
        nameColumn.setCellValueFactory(data -> new SimpleStringProperty(data.getValue().getFolderName()));
        menuPositionColumn.setCellValueFactory(data ->
                new SimpleObjectProperty<>(normalizePosition(data.getValue().getPosition())));
        menuPositionColumn.setCellFactory(column -> new MenuPositionCell());
        pathColumn.setCellValueFactory(data -> new SimpleStringProperty(data.getValue().getFolderPath()));
        destinationTable.setItems(destinations);
        destinationTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        loadDestinations();
    }

    public void setOnDestinationsChanged(Runnable onDestinationsChanged) {
        this.onDestinationsChanged = onDestinationsChanged;
    }

    private void loadDestinations() {
        runTask("Loading destinations", () -> folderManager.getAllDestinations(), list -> {
            destinations.setAll(list);
            notifyChanged();
        });
    }

    @FXML
    private void handleAdd() {
        DirectoryChooser chooser = new DirectoryChooser();
        chooser.setTitle("Select Destination Folder");
        File selected = chooser.showDialog(getWindow());
        if (selected == null) {
            return;
        }

        TextInputDialog dialog = new TextInputDialog(selected.getName());
        dialog.setTitle("Add Destination Folder");
        dialog.setHeaderText("Enter a display name for this destination");
        dialog.setContentText("Display name:");
        Optional<String> nameResult = dialog.showAndWait();
        if (nameResult.isEmpty()) {
            return;
        }

        String name = nameResult.get();
        String path = selected.getAbsolutePath();
        runTask("Adding destination", () -> {
            folderManager.addDestination(name, path);
            return folderManager.getAllDestinations();
        }, list -> {
            destinations.setAll(list);
            notifyChanged();
            showInfo("Destination added", "Added destination: " + name);
        });
    }

    @FXML
    private void handleRename() {
        Destination selected = destinationTable.getSelectionModel().getSelectedItem();
        if (selected == null) {
            showInfo("No Selection", "Please select a destination folder to rename.");
            return;
        }
        TextInputDialog dialog = new TextInputDialog(selected.getFolderName());
        dialog.setTitle("Rename Destination");
        dialog.setHeaderText("Rename destination folder");
        dialog.setContentText("Display name:");
        Optional<String> result = dialog.showAndWait();
        if (result.isEmpty()) {
            return;
        }
        int id = selected.getId();
        String newName = result.get();
        runTask("Renaming destination", () -> {
            folderManager.renameDestination(id, newName);
            return folderManager.getAllDestinations();
        }, list -> {
            destinations.setAll(list);
            notifyChanged();
            showInfo("Destination renamed", "Renamed destination to: " + newName);
        });
    }

    @FXML
    private void handleChangePath() {
        Destination selected = destinationTable.getSelectionModel().getSelectedItem();
        if (selected == null) {
            showInfo("No Selection", "Please select a destination folder to change its path.");
            return;
        }
        DirectoryChooser chooser = new DirectoryChooser();
        chooser.setTitle("Select New Destination Folder Path");
        File current = new File(selected.getFolderPath());
        if (current.exists() && current.isDirectory()) {
            chooser.setInitialDirectory(current);
        }
        File chosen = chooser.showDialog(getWindow());
        if (chosen == null) {
            return;
        }
        int id = selected.getId();
        String newPath = chosen.getAbsolutePath();
        runTask("Updating destination path", () -> {
            folderManager.changeDestinationPath(id, newPath);
            return folderManager.getAllDestinations();
        }, list -> {
            destinations.setAll(list);
            notifyChanged();
            showInfo("Destination updated", "Updated destination path.");
        });
    }

    @FXML
    private void handleRemove() {
        Destination selected = destinationTable.getSelectionModel().getSelectedItem();
        if (selected == null) {
            showInfo("No Selection", "Please select a destination folder to remove.");
            return;
        }

        Alert confirm = new Alert(Alert.AlertType.CONFIRMATION);
        confirm.setTitle("Remove Destination");
        confirm.setHeaderText("Remove destination from app?");
        confirm.setContentText("This will remove \"" + selected.getFolderName() + "\" from Radial Photo Organizer. "
                + "The real folder and its contents will NOT be deleted.");
        Optional<ButtonType> result = confirm.showAndWait();
        if (result.isEmpty() || result.get() != ButtonType.OK) {
            return;
        }

        int id = selected.getId();
        runTask("Removing destination", () -> {
            folderManager.removeDestination(id);
            return folderManager.getAllDestinations();
        }, list -> {
            destinations.setAll(list);
            notifyChanged();
            showInfo("Destination removed", "Removed destination: " + selected.getFolderName());
        });
    }

    private void applyPosition(Destination destination, Integer position) {
        runTask("Updating menu position", () -> {
            Optional<Destination> displaced = folderManager.setDestinationPosition(destination.getId(), position);
            return new PositionUpdate(folderManager.getAllDestinations(), displaced.orElse(null));
        }, result -> {
            destinations.setAll(result.destinations());
            notifyChanged();
            if (result.displaced() != null) {
                showInfo("Menu position updated",
                        "Menu position updated. \"" + RadialSlotBuilder.displayName(result.displaced())
                                + "\" is now None.");
            }
        });
    }

    private static Integer normalizePosition(Integer position) {
        return DestinationPositions.isValidSlot(position) ? position : null;
    }

    private static String labelFor(Integer position) {
        Integer normalized = normalizePosition(position);
        return MENU_POSITIONS.get(normalized == null ? 0 : normalized + 1);
    }

    private final class MenuPositionCell extends TableCell<Destination, Integer> {
        private final ComboBox<String> combo = new ComboBox<>();
        private boolean updating;

        private MenuPositionCell() {
            combo.getItems().setAll(MENU_POSITIONS);
            combo.setMaxWidth(Double.MAX_VALUE);
            combo.valueProperty().addListener((observable, oldValue, newValue) -> {
                if (updating || newValue == null) {
                    return;
                }
                Destination destination = getTableRow() == null ? null : getTableRow().getItem();
                if (destination == null) {
                    return;
                }
                int index = MENU_POSITIONS.indexOf(newValue);
                Integer position = index <= 0 ? null : index - 1;
                if (Objects.equals(destination.getPosition(), position)) {
                    return;
                }
                applyPosition(destination, position);
            });
        }

        @Override
        protected void updateItem(Integer item, boolean empty) {
            super.updateItem(item, empty);
            if (empty || getTableRow() == null || getTableRow().getItem() == null) {
                setGraphic(null);
                return;
            }
            updating = true;
            combo.setValue(labelFor(item));
            updating = false;
            setGraphic(combo);
        }
    }

    private record PositionUpdate(List<Destination> destinations, Destination displaced) {
    }

    private <T> void runTask(String action, ThrowingSupplier<T> work, java.util.function.Consumer<T> onSuccess) {
        Task<T> task = new Task<>() {
            @Override
            protected T call() throws Exception {
                return work.get();
            }
        };
        task.setOnSucceeded(e -> onSuccess.accept(task.getValue()));
        task.setOnFailed(e -> {
            // The combo may have moved optimistically; restore it from the unchanged row data.
            destinationTable.refresh();
            Throwable ex = task.getException();
            String message = ex instanceof IllegalArgumentException
                    ? ex.getMessage()
                    : "An unexpected error occurred while " + action.toLowerCase() + ".";
            showError(action + " failed", message, ex);
        });
        Thread thread = new Thread(task, "destinations-" + action.toLowerCase().replace(' ', '-'));
        thread.setDaemon(true);
        thread.start();
    }

    private void notifyChanged() {
        if (onDestinationsChanged != null) {
            onDestinationsChanged.run();
        }
    }

    private Window getWindow() {
        return destinationTable.getScene() != null ? destinationTable.getScene().getWindow() : null;
    }

    private void showInfo(String title, String message) {
        if (toastManager != null) {
            toastManager.showSuccess(message);
        } else {
            Alert alert = new Alert(Alert.AlertType.INFORMATION);
            alert.setTitle(title);
            alert.setHeaderText(null);
            alert.setContentText(message);
            alert.showAndWait();
        }
    }

    private void showError(String title, String message, Throwable ex) {
        if (ex != null && !(ex instanceof IllegalArgumentException)) {
            org.slf4j.LoggerFactory.getLogger(DestinationController.class).error("{}: {}", title, message, ex);
        }
        if (toastManager != null) {
            String details = message + (ex != null && ex.getMessage() != null && !ex.getMessage().equals(message) ? "\n\n" + ex.getMessage() : "");
            toastManager.showError(title, () -> {
                Alert alert = new Alert(Alert.AlertType.ERROR);
                alert.setTitle("Error Details");
                alert.setHeaderText(title);
                alert.setContentText(details);
                alert.setResizable(true);
                alert.showAndWait();
            });
        } else {
            Alert alert = new Alert(Alert.AlertType.ERROR);
            alert.setTitle("Error");
            alert.setHeaderText(title);
            alert.setContentText(message);
            alert.showAndWait();
        }
    }

    @FunctionalInterface
    private interface ThrowingSupplier<T> {
        T get() throws Exception;
    }
}
