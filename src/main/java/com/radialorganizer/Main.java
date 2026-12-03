package com.radialorganizer;

import com.radialorganizer.controller.DashboardController;
import com.radialorganizer.controller.DestinationController;
import com.radialorganizer.controller.MainController;
import com.radialorganizer.controller.PhotoController;
import com.radialorganizer.controller.PlaceholderController;
import com.radialorganizer.database.DatabaseConnection;
import com.radialorganizer.database.DatabaseRepository;
import com.radialorganizer.manager.FolderManager;
import com.radialorganizer.manager.PhotoManager;
import com.radialorganizer.service.HistoryService;
import com.radialorganizer.service.SortingService;
import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.stage.Stage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class Main extends Application {
    private static final Logger log = LoggerFactory.getLogger(Main.class);

    private DatabaseConnection databaseConnection;
    private DatabaseRepository repository;
    private FolderManager folderManager;
    private PhotoManager photoManager;
    private SortingService sortingService;
    private HistoryService historyService;

    @Override
    public void start(Stage primaryStage) {
        try {
            initializeServices();

            FXMLLoader loader = new FXMLLoader(getClass().getResource("/fxml/main.fxml"));
            loader.setControllerFactory(this::createController);
            Parent root = loader.load();

            Scene scene = new Scene(root, 1280, 800);
            var css = getClass().getResource("/css/dark-theme.css");
            if (css != null) {
                scene.getStylesheets().add(css.toExternalForm());
            }

            primaryStage.setTitle("Radial Photo Organizer");
            primaryStage.setMinWidth(1000);
            primaryStage.setMinHeight(700);
            primaryStage.setScene(scene);
            primaryStage.show();
            log.info("Application started.");
        } catch (Exception e) {
            log.error("Startup failed", e);
            showStartupError(e);
        }
    }

    private void initializeServices() throws Exception {
        databaseConnection = new DatabaseConnection();
        databaseConnection.initialize();
        repository = new DatabaseRepository(databaseConnection);
        folderManager = new FolderManager(repository);
        photoManager = new PhotoManager();
        sortingService = new SortingService(repository);
        historyService = new HistoryService(repository);
        sortingService.recoverInterruptedOnStartup();
    }

    private Object createController(Class<?> type) {
        try {
            if (type == MainController.class) {
                return new MainController(this::createController);
            }
            if (type == DashboardController.class) {
                return new DashboardController(folderManager, historyService);
            }
            if (type == PhotoController.class) {
                return new PhotoController(photoManager, folderManager, sortingService, historyService);
            }
            if (type == DestinationController.class) {
                return new DestinationController(folderManager);
            }
            if (type == PlaceholderController.class) {
                return new PlaceholderController();
            }
            return type.getDeclaredConstructor().newInstance();
        } catch (Exception e) {
            throw new RuntimeException("Failed to create controller: " + type.getName(), e);
        }
    }

    private void showStartupError(Exception e) {
        Alert alert = new Alert(Alert.AlertType.ERROR);
        alert.setTitle("Startup Error");
        alert.setHeaderText("Radial Photo Organizer could not start");
        alert.setContentText("An unexpected error occurred during startup. Check the log file under %APPDATA%\\RadialPhotoOrganizer\\logs for details.");
        alert.showAndWait();
    }

    public static void main(String[] args) {
        launch(args);
    }
}
