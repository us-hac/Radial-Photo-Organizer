package com.radialorganizer.controller;

import com.radialorganizer.manager.FolderManager;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.scene.control.Alert;
import javafx.scene.control.Label;

public class DashboardController {
    @FXML private Label destinationCountLabel;
    @FXML private Label sourceFolderLabel;

    private final FolderManager folderManager;

    public DashboardController(FolderManager folderManager) {
        this.folderManager = folderManager;
    }

    @FXML
    private void initialize() {
        refresh();
    }

    public void refresh() {
        Task<Integer> task = new Task<>() {
            @Override
            protected Integer call() throws Exception {
                return folderManager.getDestinationCount();
            }
        };
        task.setOnSucceeded(e -> destinationCountLabel.setText(String.valueOf(task.getValue())));
        task.setOnFailed(e -> {
            destinationCountLabel.setText("-");
            showError("Could not load destination count.", task.getException());
        });
        Thread t = new Thread(task, "dashboard-count");
        t.setDaemon(true);
        t.start();
    }

    public void setCurrentSourceFolder(String folder) {
        if (folder == null || folder.isBlank()) {
            sourceFolderLabel.setText("-");
        } else {
            sourceFolderLabel.setText(folder);
        }
    }

    private void showError(String message, Throwable ex) {
        Alert alert = new Alert(Alert.AlertType.ERROR);
        alert.setTitle("Dashboard Error");
        alert.setHeaderText("Dashboard data unavailable");
        alert.setContentText(message);
        alert.showAndWait();
        if (ex != null) {
            ex.printStackTrace();
        }
    }
}
