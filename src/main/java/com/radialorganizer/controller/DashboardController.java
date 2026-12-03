package com.radialorganizer.controller;

import com.radialorganizer.manager.FolderManager;
import com.radialorganizer.model.SortingRecord;
import com.radialorganizer.service.HistoryService;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.scene.control.Alert;
import javafx.scene.control.Label;
import javafx.scene.layout.VBox;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;

public class DashboardController {
    private static final Logger log = LoggerFactory.getLogger(DashboardController.class);
    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.systemDefault());

    @FXML private Label destinationCountLabel;
    @FXML private Label sourceFolderLabel;
    @FXML private Label totalOrganizedLabel;
    @FXML private Label successCountLabel;
    @FXML private Label failedCountLabel;
    @FXML private VBox recentActivityBox;

    private final FolderManager folderManager;
    private final HistoryService historyService;

    public DashboardController(FolderManager folderManager, HistoryService historyService) {
        this.folderManager = folderManager;
        this.historyService = historyService;
    }

    @FXML
    private void initialize() {
        refresh();
    }

    public void refresh() {
        Task<DashboardData> task = new Task<>() {
            @Override
            protected DashboardData call() throws Exception {
                int destCount = folderManager.getDestinationCount();
                long success = historyService.getSuccessfulCount();
                long failed = historyService.getFailedCount();
                List<SortingRecord> recent = historyService.getRecent(5);
                return new DashboardData(destCount, success, failed, recent);
            }
        };
        task.setOnSucceeded(e -> {
            DashboardData data = task.getValue();
            destinationCountLabel.setText(String.valueOf(data.destinationCount));
            totalOrganizedLabel.setText(String.valueOf(data.successCount));
            successCountLabel.setText(String.valueOf(data.successCount));
            failedCountLabel.setText(String.valueOf(data.failedCount));
            renderRecent(data.recent);
        });
        task.setOnFailed(e -> {
            log.error("Failed to load dashboard data", task.getException());
            destinationCountLabel.setText("-");
            totalOrganizedLabel.setText("-");
            successCountLabel.setText("-");
            failedCountLabel.setText("-");
            showError("Could not load dashboard data.", task.getException());
        });
        Thread t = new Thread(task, "dashboard-load");
        t.setDaemon(true);
        t.start();
    }

    private void renderRecent(List<SortingRecord> recent) {
        recentActivityBox.getChildren().clear();
        if (recent == null || recent.isEmpty()) {
            Label empty = new Label("No sorting activity yet.");
            empty.getStyleClass().add("page-subtitle");
            recentActivityBox.getChildren().add(empty);
            return;
        }
        for (SortingRecord r : recent) {
            String when = r.getTimestamp() == null ? "-" : DATE_FORMAT.format(r.getTimestamp());
            String name = r.getFinalFilename() != null ? r.getFinalFilename() : r.getOriginalFilename();
            String status = r.getStatus() == null ? "-" : r.getStatus().name();
            String detail = status + " — " + name + " (" + when + ")";
            if (r.getErrorMessage() != null && !r.getErrorMessage().isBlank()) {
                detail += " — " + r.getErrorMessage();
            }
            Label label = new Label(detail);
            label.getStyleClass().add("page-subtitle");
            label.setWrapText(true);
            recentActivityBox.getChildren().add(label);
        }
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
        log.error("Dashboard error shown to user: {}", message, ex);
    }

    private record DashboardData(int destinationCount, long successCount, long failedCount, List<SortingRecord> recent) {}
}
