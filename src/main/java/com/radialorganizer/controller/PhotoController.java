package com.radialorganizer.controller;

import com.radialorganizer.manager.FolderManager;
import com.radialorganizer.manager.PhotoManager;
import com.radialorganizer.model.BatchResult;
import com.radialorganizer.model.Destination;
import com.radialorganizer.model.DuplicatePolicy;
import com.radialorganizer.model.Photo;
import com.radialorganizer.model.SortResult;
import com.radialorganizer.service.HistoryService;
import com.radialorganizer.service.SortingService;
import com.radialorganizer.radial.RadialMenuConfig;
import com.radialorganizer.radial.RadialMenuController;
import com.radialorganizer.radial.RadialSlot;
import com.radialorganizer.radial.RadialSlotBuilder;
import com.radialorganizer.ui.ToastManager;
import javafx.application.Platform;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.ComboBoxBase;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextInputControl;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.TilePane;
import javafx.scene.layout.VBox;
import javafx.stage.DirectoryChooser;
import javafx.stage.Window;
import javafx.util.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Collectors;

public class PhotoController {
    private static final Logger log = LoggerFactory.getLogger(PhotoController.class);
    private static final double THUMBNAIL_SIZE = 160;
    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.systemDefault());

    @FXML private BorderPane rootPane;
    @FXML private TilePane thumbnailGrid;
    @FXML private ScrollPane gridScrollPane;
    @FXML private Label emptyStateLabel;
    @FXML private Label selectionLabel;
    @FXML private Label folderLabel;
    @FXML private StackPane previewContainer;
    @FXML private ImageView previewImageView;
    @FXML private Label previewPlaceholder;
    @FXML private Label previewNameLabel;
    @FXML private Label previewSizeLabel;
    @FXML private Label previewDimensionsLabel;
    @FXML private Label previewModifiedLabel;

    // Temporary M2 move buttons are gone; the radial menu replaces them.
    @FXML private ComboBox<DuplicatePolicy> duplicatePolicyCombo;
    @FXML private CheckBox confirmOnKeyCheck;
    @FXML private CheckBox hideProcessedCheck;
    @FXML private ProgressBar moveProgressBar;
    @FXML private Label moveProgressLabel;
    @FXML private Label sortProgressLabel;

    private final PhotoManager photoManager;
    private final FolderManager folderManager;
    private final SortingService sortingService;
    private final HistoryService historyService;
    private final RadialMenuController radialMenuController = new RadialMenuController();
    private ToastManager toastManager;
    private StackPane overlay;

    private final List<Photo> photos = new ArrayList<>();
    private final List<VBox> cells = new ArrayList<>();
    private final LinkedHashSet<Integer> selectedIndices = new LinkedHashSet<>();
    private final Set<Integer> processedIndices = new HashSet<>();
    private int anchorIndex = -1;
    private int lastSelectedIndex = -1;
    private String currentSourceFolder;
    private Consumer<String> onSourceFolderChanged;
    private Runnable onSortingChanged;
    private Image currentPreviewImage;
    private List<Destination> activeDestinations = new ArrayList<>();
    private long currentSessionId = -1;
    private boolean moveInProgress = false;
    private boolean loadingConfirmOnKey = false;
    private double lastMouseSceneX;
    private double lastMouseSceneY;
    private boolean hasMousePosition = false;
    private int sessionMoved = 0;
    private int sessionSkipped = 0;
    private int sessionFailed = 0;

    public PhotoController(PhotoManager photoManager, FolderManager folderManager,
                           SortingService sortingService, HistoryService historyService) {
        this.photoManager = photoManager;
        this.folderManager = folderManager;
        this.sortingService = sortingService;
        this.historyService = historyService;
    }

    @FXML
    private void initialize() {
        previewImageView.fitWidthProperty().bind(previewContainer.widthProperty().subtract(20));
        previewImageView.fitHeightProperty().bind(previewContainer.heightProperty().subtract(20));
        previewPlaceholder.setVisible(true);
        previewImageView.setVisible(false);
        updateSelectionStatus();
        updateSortProgress();

        duplicatePolicyCombo.getItems().setAll(DuplicatePolicy.RENAME, DuplicatePolicy.SKIP, DuplicatePolicy.CANCEL);
        duplicatePolicyCombo.setValue(DuplicatePolicy.RENAME);
        duplicatePolicyCombo.valueProperty().addListener((obs, oldV, newV) -> {
            if (newV != null) saveDuplicatePolicy(newV);
        });
        loadDuplicatePolicy();

        confirmOnKeyCheck.setSelected(false);
        confirmOnKeyCheck.selectedProperty().addListener((obs, oldValue, newValue) -> {
            if (!loadingConfirmOnKey) {
                saveConfirmOnKey(newValue);
            }
        });
        loadConfirmOnKey();

        hideProcessedCheck.setSelected(true);
        hideProcessedCheck.selectedProperty().addListener((obs, o, n) -> applyProcessedVisibility());

        moveProgressBar.setVisible(false);
        moveProgressBar.setManaged(false);
        moveProgressLabel.setVisible(false);
        moveProgressLabel.setManaged(false);

        gridScrollPane.viewportBoundsProperty().addListener((obs, oldB, newB) -> {
            double width = newB.getWidth();
            if (width > 0) {
                int cols = Math.max(2, (int) (width / (THUMBNAIL_SIZE + 40)));
                thumbnailGrid.setPrefColumns(cols);
            }
        });

        rootPane.addEventFilter(KeyEvent.KEY_PRESSED, this::handleKeyPressed);
        rootPane.addEventFilter(MouseEvent.MOUSE_MOVED, this::trackPointer);
        rootPane.addEventFilter(MouseEvent.MOUSE_DRAGGED, this::trackPointer);
        rootPane.setFocusTraversable(true);
        rootPane.sceneProperty().addListener((obs, oldScene, newScene) -> {
            if (newScene != null) Platform.runLater(rootPane::requestFocus);
        });
        // Navigating to another sidebar page removes this page from the scene.
        rootPane.parentProperty().addListener((obs, oldParent, newParent) -> {
            if (newParent == null) {
                radialMenuController.cancel();
            }
        });

        gridScrollPane.setOnMouseClicked(event -> {
            if (event.getButton() == MouseButton.SECONDARY) {
                openRadialMenu(event.getSceneX(), event.getSceneY());
                event.consume();
            }
        });
        previewContainer.setOnMouseClicked(event -> {
            if (event.getButton() == MouseButton.SECONDARY) {
                openRadialMenu(event.getSceneX(), event.getSceneY());
                event.consume();
            }
        });

        refreshDestinations();
    }

    public void setOnSourceFolderChanged(Consumer<String> onSourceFolderChanged) {
        this.onSourceFolderChanged = onSourceFolderChanged;
    }

    public void setOnSortingChanged(Runnable onSortingChanged) {
        this.onSortingChanged = onSortingChanged;
    }

    public void setToastManager(ToastManager toastManager) {
        this.toastManager = toastManager;
    }

    /** The main window's overlay StackPane, shared with toasts. */
    public void setOverlay(StackPane overlay) {
        this.overlay = overlay;
        radialMenuController.setOverlay(overlay);
    }

    public String getCurrentSourceFolder() {
        return currentSourceFolder;
    }

    public void refreshDestinations() {
        Task<List<Destination>> task = new Task<>() {
            @Override
            protected List<Destination> call() throws Exception {
                return folderManager.getAllDestinations().stream()
                        .filter(Destination::isActive)
                        .collect(Collectors.toList());
            }
        };
        task.setOnSucceeded(e -> activeDestinations = task.getValue());
        task.setOnFailed(e -> log.error("Failed to load destinations for the radial menu", task.getException()));
        Thread t = new Thread(task, "load-destinations-for-radial-menu");
        t.setDaemon(true);
        t.start();
    }

    private void loadDuplicatePolicy() {
        Task<DuplicatePolicy> task = new Task<>() {
            @Override
            protected DuplicatePolicy call() throws Exception {
                return historyService.getDuplicatePolicy();
            }
        };
        task.setOnSucceeded(e -> duplicatePolicyCombo.setValue(task.getValue()));
        task.setOnFailed(e -> log.warn("Could not load duplicate policy, using RENAME", task.getException()));
        Thread t = new Thread(task, "load-duplicate-policy");
        t.setDaemon(true);
        t.start();
    }

    private void saveDuplicatePolicy(DuplicatePolicy policy) {
        Task<Void> task = new Task<>() {
            @Override
            protected Void call() throws Exception {
                historyService.setDuplicatePolicy(policy);
                return null;
            }
        };
        task.setOnFailed(e -> log.warn("Could not save duplicate policy", task.getException()));
        Thread t = new Thread(task, "save-duplicate-policy");
        t.setDaemon(true);
        t.start();
    }

    private void loadConfirmOnKey() {
        Task<Boolean> task = new Task<>() {
            @Override
            protected Boolean call() throws Exception {
                return historyService.getRadialConfirmOnKey();
            }
        };
        task.setOnSucceeded(e -> {
            loadingConfirmOnKey = true;
            confirmOnKeyCheck.setSelected(Boolean.TRUE.equals(task.getValue()));
            loadingConfirmOnKey = false;
        });
        task.setOnFailed(e -> log.warn("Could not load radial confirm-on-key setting", task.getException()));
        Thread t = new Thread(task, "load-confirm-on-key");
        t.setDaemon(true);
        t.start();
    }

    private void saveConfirmOnKey(boolean confirmOnKey) {
        Task<Void> task = new Task<>() {
            @Override
            protected Void call() throws Exception {
                historyService.setRadialConfirmOnKey(confirmOnKey);
                return null;
            }
        };
        task.setOnFailed(e -> log.warn("Could not save radial confirm-on-key setting", task.getException()));
        Thread t = new Thread(task, "save-confirm-on-key");
        t.setDaemon(true);
        t.start();
    }

    @FXML
    private void handleSelectSourceFolder() {
        DirectoryChooser chooser = new DirectoryChooser();
        chooser.setTitle("Select Source Folder");
        if (currentSourceFolder != null) {
            File current = new File(currentSourceFolder);
            if (current.exists() && current.isDirectory()) {
                chooser.setInitialDirectory(current);
            }
        }
        Window window = rootPane.getScene() != null ? rootPane.getScene().getWindow() : null;
        File selected = chooser.showDialog(window);
        if (selected == null) {
            return;
        }
        loadFolder(selected.toPath());
    }

    private void loadFolder(Path folder) {
        emptyStateLabel.setText("Loading photos...");
        emptyStateLabel.setVisible(true);
        thumbnailGrid.getChildren().clear();
        photos.clear();
        cells.clear();
        processedIndices.clear();
        clearSelection(false);
        clearPreview();
        sessionMoved = 0;
        sessionSkipped = 0;
        sessionFailed = 0;
        currentSessionId = -1;
        updateSortProgress();

        Task<List<Photo>> scanTask = new Task<>() {
            @Override
            protected List<Photo> call() throws Exception {
                return photoManager.scanFolder(folder);
            }
        };
        scanTask.setOnSucceeded(e -> {
            List<Photo> scanned = scanTask.getValue();
            currentSourceFolder = folder.toAbsolutePath().normalize().toString();
            folderLabel.setText(currentSourceFolder);
            if (onSourceFolderChanged != null) {
                onSourceFolderChanged.accept(currentSourceFolder);
            }
            photos.addAll(scanned);
            buildGrid();
            if (photos.isEmpty()) {
                emptyStateLabel.setText("No supported images found in this folder.");
                emptyStateLabel.setVisible(true);
            } else {
                emptyStateLabel.setVisible(false);
                startSession(currentSourceFolder);
                selectSingle(nextUnprocessedFrom(-1, 1));
            }
            updateSelectionStatus();
            updateSortProgress();
            updateMoveControlsState();
        });
        scanTask.setOnFailed(e -> {
            emptyStateLabel.setText("Could not load the selected folder.");
            emptyStateLabel.setVisible(true);
            log.error("Failed to scan folder {}", folder, scanTask.getException());
            String details = scanTask.getException() == null ? "Unknown error" : scanTask.getException().getMessage();
            showErrorToast("Folder Load Failed", "The selected folder could not be scanned. Please check permissions and try again.\n\n" + details);
        });
        Thread t = new Thread(scanTask, "photo-scan");
        t.setDaemon(true);
        t.start();
    }

    private void startSession(String sourceFolder) {
        Task<Long> task = new Task<>() {
            @Override
            protected Long call() throws Exception {
                return historyService.startSession(sourceFolder).getId();
            }
        };
        task.setOnSucceeded(e -> {
            currentSessionId = task.getValue();
            log.info("Started sorting session {} for {}", currentSessionId, sourceFolder);
        });
        task.setOnFailed(e -> log.error("Failed to create sorting session", task.getException()));
        Thread t = new Thread(task, "create-session");
        t.setDaemon(true);
        t.start();
    }

    private void completeSessionIfDone() {
        if (photos.isEmpty()) return;
        boolean allProcessed = processedIndices.size() >= photos.size();
        if (!allProcessed) return;
        log.info("All photos processed in session {}", currentSessionId);
        if (currentSessionId > 0) {
            long sid = currentSessionId;
            Task<Void> task = new Task<>() {
                @Override
                protected Void call() throws Exception {
                    historyService.completeSession(sid);
                    return null;
                }
            };
            task.setOnFailed(e -> log.error("Failed to complete session {}", sid, task.getException()));
            Thread t = new Thread(task, "complete-session");
            t.setDaemon(true);
            t.start();
        }
        String msg = "All photos sorted! Moved: " + sessionMoved + ", Skipped: " + sessionSkipped + ", Failed: " + sessionFailed + ".";
        if (toastManager != null) {
            toastManager.showSuccess(msg, Duration.seconds(6));
        } else {
            showInfo("All photos sorted!", msg);
        }
        if (onSortingChanged != null) onSortingChanged.run();
    }
    private void buildGrid() {
        thumbnailGrid.getChildren().clear();
        cells.clear();
        for (int i = 0; i < photos.size(); i++) {
            Photo photo = photos.get(i);
            VBox cell = createThumbnailCell(photo, i);
            cells.add(cell);
            thumbnailGrid.getChildren().add(cell);
        }
    }

    private VBox createThumbnailCell(Photo photo, int index) {
        ImageView imageView = new ImageView();
        imageView.setFitWidth(THUMBNAIL_SIZE);
        imageView.setFitHeight(THUMBNAIL_SIZE);
        imageView.setPreserveRatio(true);
        imageView.setSmooth(true);

        Label errorIndicator = new Label("Unreadable");
        errorIndicator.getStyleClass().add("thumb-error");
        errorIndicator.setVisible(false);
        errorIndicator.setManaged(false);

        Label processedBadge = new Label("✓");
        processedBadge.getStyleClass().add("thumb-processed-badge");
        processedBadge.setVisible(false);
        processedBadge.setManaged(false);
        StackPane.setAlignment(processedBadge, Pos.TOP_RIGHT);

        StackPane imageHolder = new StackPane(imageView, errorIndicator, processedBadge);
        imageHolder.getStyleClass().add("thumb-image-holder");
        imageHolder.setPrefSize(THUMBNAIL_SIZE + 8, THUMBNAIL_SIZE + 8);
        imageHolder.setMinSize(THUMBNAIL_SIZE + 8, THUMBNAIL_SIZE + 8);
        imageHolder.setMaxSize(THUMBNAIL_SIZE + 8, THUMBNAIL_SIZE + 8);

        Label nameLabel = new Label(photo.getFileName());
        nameLabel.getStyleClass().add("thumb-name");
        nameLabel.setMaxWidth(THUMBNAIL_SIZE + 8);
        nameLabel.setWrapText(false);
        nameLabel.setEllipsisString("...");

        VBox cell = new VBox(6, imageHolder, nameLabel);
        cell.setAlignment(Pos.TOP_CENTER);
        cell.getStyleClass().add("thumb-cell");
        cell.setPrefWidth(THUMBNAIL_SIZE + 16);
        cell.setOnMouseClicked(event -> {
            if (event.getButton() == MouseButton.SECONDARY) {
                handleThumbnailRightClick(event, index);
            } else {
                handleCellClick(event, index);
            }
        });

        loadThumbnail(photo, imageView, errorIndicator);
        return cell;
    }

    private void loadThumbnail(Photo photo, ImageView imageView, Label errorIndicator) {
        String uri = photo.getPath().toUri().toString();
        Image image = new Image(uri, THUMBNAIL_SIZE, THUMBNAIL_SIZE, true, true, true);
        imageView.setImage(image);

        image.errorProperty().addListener((obs, wasError, isError) -> {
            if (isError) markUnreadable(photo, imageView, errorIndicator);
        });
        image.progressProperty().addListener((obs, oldP, newP) -> {
            if (newP.doubleValue() >= 1.0 && image.isError()) {
                markUnreadable(photo, imageView, errorIndicator);
            }
        });
        if (image.isError()) {
            markUnreadable(photo, imageView, errorIndicator);
        }
    }

    private void markUnreadable(Photo photo, ImageView imageView, Label errorIndicator) {
        photo.setUnreadable(true);
        imageView.setImage(null);
        errorIndicator.setVisible(true);
        errorIndicator.setManaged(true);
    }

    private void handleCellClick(MouseEvent event, int index) {
        if (event.getButton() != MouseButton.PRIMARY) return;
        rootPane.requestFocus();
        if (isProcessed(index)) return; // processed photos excluded from selection
        if (event.isShiftDown()) {
            selectRange(anchorIndex < 0 ? index : anchorIndex, index);
        } else if (event.isControlDown()) {
            toggleSelection(index);
        } else {
            selectSingle(index);
        }
        event.consume();
    }

    private void handleThumbnailRightClick(MouseEvent event, int index) {
        // Right-clicking an unselected, unprocessed thumbnail selects only that thumbnail.
        // Right-clicking an already selected thumbnail keeps the whole multi-selection.
        if (!isProcessed(index) && !selectedIndices.contains(index)) {
            selectSingle(index);
        }
        openRadialMenu(event.getSceneX(), event.getSceneY());
        event.consume();
    }

    private void selectSingle(int index) {
        if (index < 0 || index >= photos.size()) {
            clearSelection(true);
            return;
        }
        selectedIndices.clear();
        selectedIndices.add(index);
        anchorIndex = index;
        lastSelectedIndex = index;
        refreshSelectionStyles();
        updateSelectionStatus();
        updateMoveControlsState();
        showPreview(index);
    }

    private void toggleSelection(int index) {
        if (index < 0 || index >= photos.size() || isProcessed(index)) return;
        if (selectedIndices.contains(index)) {
            selectedIndices.remove(index);
            if (lastSelectedIndex == index) {
                lastSelectedIndex = selectedIndices.isEmpty() ? -1 : selectedIndices.getLast();
            }
        } else {
            selectedIndices.add(index);
            lastSelectedIndex = index;
        }
        anchorIndex = index;
        refreshSelectionStyles();
        updateSelectionStatus();
        updateMoveControlsState();
        if (lastSelectedIndex >= 0) {
            showPreview(lastSelectedIndex);
        } else {
            clearPreview();
        }
    }

    private void selectRange(int from, int to) {
        if (photos.isEmpty()) return;
        int start = Math.max(0, Math.min(from, to));
        int end = Math.min(photos.size() - 1, Math.max(from, to));
        selectedIndices.clear();
        for (int i = start; i <= end; i++) {
            if (!isProcessed(i)) selectedIndices.add(i);
        }
        lastSelectedIndex = to;
        if (isProcessed(lastSelectedIndex) && !selectedIndices.isEmpty()) {
            lastSelectedIndex = selectedIndices.getLast();
        }
        refreshSelectionStyles();
        updateSelectionStatus();
        updateMoveControlsState();
        if (lastSelectedIndex >= 0) showPreview(lastSelectedIndex);
    }

    private void selectAll() {
        if (photos.isEmpty()) return;
        selectedIndices.clear();
        for (int i = 0; i < photos.size(); i++) {
            if (!isProcessed(i)) selectedIndices.add(i);
        }
        if (selectedIndices.isEmpty()) {
            lastSelectedIndex = -1;
        } else if (lastSelectedIndex < 0 || isProcessed(lastSelectedIndex)) {
            lastSelectedIndex = selectedIndices.getLast();
        }
        anchorIndex = selectedIndices.isEmpty() ? -1 : selectedIndices.getFirst();
        refreshSelectionStyles();
        updateSelectionStatus();
        updateMoveControlsState();
        if (lastSelectedIndex >= 0) showPreview(lastSelectedIndex);
    }

    private void clearSelection(boolean updateUi) {
        selectedIndices.clear();
        anchorIndex = -1;
        lastSelectedIndex = -1;
        if (updateUi) {
            refreshSelectionStyles();
            updateSelectionStatus();
            updateMoveControlsState();
            clearPreview();
        }
    }

    private void refreshSelectionStyles() {
        for (int i = 0; i < cells.size(); i++) {
            VBox cell = cells.get(i);
            cell.getStyleClass().remove("selected");
            if (selectedIndices.contains(i)) {
                cell.getStyleClass().add("selected");
            }
        }
    }

    private boolean isProcessed(int index) {
        return processedIndices.contains(index);
    }

    private void markProcessed(int index) {
        processedIndices.add(index);
        selectedIndices.remove(index);
        if (index >= 0 && index < cells.size()) {
            VBox cell = cells.get(index);
            if (!cell.getStyleClass().contains("processed")) {
                cell.getStyleClass().add("processed");
            }
            StackPane holder = (StackPane) cell.getChildren().get(0);
            for (var node : holder.getChildren()) {
                if (node.getStyleClass().contains("thumb-processed-badge")) {
                    node.setVisible(true);
                    node.setManaged(true);
                }
            }
            applyProcessedVisibilityForCell(index);
        }
    }

    private void applyProcessedVisibility() {
        for (int i = 0; i < cells.size(); i++) {
            applyProcessedVisibilityForCell(i);
        }
    }

    private void applyProcessedVisibilityForCell(int index) {
        if (index < 0 || index >= cells.size()) return;
        boolean hide = hideProcessedCheck != null && hideProcessedCheck.isSelected() && isProcessed(index);
        VBox cell = cells.get(index);
        cell.setVisible(!hide);
        cell.setManaged(!hide);
    }

    private List<Integer> getSelectedUnprocessedIndices() {
        return selectedIndices.stream().filter(i -> !isProcessed(i)).sorted().collect(Collectors.toList());
    }

    private void updateMoveControlsState() {
        duplicatePolicyCombo.setDisable(moveInProgress);
        if (confirmOnKeyCheck != null) {
            confirmOnKeyCheck.setDisable(moveInProgress);
        }
    }
    private void updateSelectionStatus() {
        int count = selectedIndices.size();
        if (photos.isEmpty()) {
            selectionLabel.setText(currentSourceFolder == null ? "No folder selected" : "No supported images");
        } else if (count == 0) {
            selectionLabel.setText(photos.size() + " photos");
        } else if (count == 1) {
            selectionLabel.setText("1 selected of " + photos.size());
        } else {
            selectionLabel.setText(count + " selected of " + photos.size());
        }
    }

    private void updateSortProgress() {
        if (photos.isEmpty()) {
            sortProgressLabel.setText("");
        } else {
            sortProgressLabel.setText(processedIndices.size() + " of " + photos.size() + " processed");
        }
    }

    private void moveSelectionTo(Destination destination) {
        if (moveInProgress || destination == null) return;
        List<Integer> indices = getSelectedUnprocessedIndices();
        if (indices.isEmpty()) return;

        Path destPath = Path.of(destination.getFolderPath());
        String destinationDisplayName = RadialSlotBuilder.displayName(destination);
        List<Path> sources = new ArrayList<>();
        for (int idx : indices) {
            Photo p = photos.get(idx);
            sources.add(p.getPath());
        }

        DuplicatePolicy policy = duplicatePolicyCombo.getValue() == null ? DuplicatePolicy.RENAME : duplicatePolicyCombo.getValue();
        int total = sources.size();
        int maxIndex = indices.stream().mapToInt(Integer::intValue).max().orElse(-1);

        moveInProgress = true;
        updateMoveControlsState();
        moveProgressBar.setProgress(0);
        moveProgressBar.setVisible(true);
        moveProgressBar.setManaged(true);
        moveProgressLabel.setText("Moving 0 of " + total);
        moveProgressLabel.setVisible(true);
        moveProgressLabel.setManaged(true);

        log.info("Starting batch move: {} file(s) to {} ({}) with policy {}", total, destinationDisplayName, destPath, policy);

        Task<BatchResult> task = new Task<>() {
            @Override
            protected BatchResult call() {
                return sortingService.sortFiles(sources, destPath, policy, currentSessionId, progress -> {
                    updateProgress(progress.completed(), progress.total());
                    updateMessage("Moving " + progress.completed() + " of " + progress.total());
                });
            }
        };
        moveProgressBar.progressProperty().bind(task.progressProperty());
        moveProgressLabel.textProperty().bind(task.messageProperty());

        task.setOnSucceeded(e -> {
            moveProgressBar.progressProperty().unbind();
            moveProgressLabel.textProperty().unbind();
            finishMove(task.getValue(), indices, maxIndex, total, destinationDisplayName);
        });
        task.setOnFailed(e -> {
            moveProgressBar.progressProperty().unbind();
            moveProgressLabel.textProperty().unbind();
            moveInProgress = false;
            moveProgressBar.setVisible(false);
            moveProgressBar.setManaged(false);
            moveProgressLabel.setVisible(false);
            moveProgressLabel.setManaged(false);
            updateMoveControlsState();
            log.error("Batch move task failed unexpectedly", task.getException());
            String details = task.getException() == null ? "Unknown error" : task.getException().getMessage();
            showErrorToast("Move to " + destinationDisplayName + " failed", "An unexpected error occurred while moving files.\n\n" + details);
        });

        Thread t = new Thread(task, "batch-move");
        t.setDaemon(true);
        t.start();
    }

    private void finishMove(BatchResult batch, List<Integer> selectedIndicesAtStart, int maxIndex, int requestedCount, String destinationDisplayName) {
        moveInProgress = false;
        moveProgressBar.setVisible(false);
        moveProgressBar.setManaged(false);
        moveProgressLabel.setVisible(false);
        moveProgressLabel.setManaged(false);

        List<SortResult> results = batch.getResults();
        int moved = 0;
        int skipped = 0;
        int failed = 0;
        List<String> failures = new ArrayList<>();

        // Map results back to selected indices in order
        for (int i = 0; i < results.size() && i < selectedIndicesAtStart.size(); i++) {
            SortResult r = results.get(i);
            int photoIndex = selectedIndicesAtStart.get(i);
            if (r.isSuccess()) {
                moved++;
                sessionMoved++;
                Photo p = photos.get(photoIndex);
                if (r.getFinalPath() != null) {
                    p.setPath(r.getFinalPath());
                    p.setFileName(r.getFinalFilename());
                }
                markProcessed(photoIndex);
            } else if (r.isSkipped()) {
                skipped++;
                sessionSkipped++;
            } else if (r.isFailed()) {
                failed++;
                sessionFailed++;
                String reason = r.getErrorMessage() == null ? "Unknown error" : r.getErrorMessage();
                failures.add(r.getOriginalFilename() + ": " + reason);
            }
        }

        // After batch: failed/skipped stay unprocessed and stay selected.
        selectedIndices.clear();
        for (int i = 0; i < results.size() && i < selectedIndicesAtStart.size(); i++) {
            SortResult r = results.get(i);
            if (!r.isSuccess()) {
                int idx = selectedIndicesAtStart.get(i);
                if (!isProcessed(idx)) selectedIndices.add(idx);
            }
        }

        refreshSelectionStyles();
        updateSelectionStatus();
        updateSortProgress();
        updateMoveControlsState();
        applyProcessedVisibility();

        if (moved > 0) {
            advanceAfterMove(selectedIndicesAtStart, maxIndex, moved == 1);
        } else {
            // All failed or skipped - stay where we are, keep selection/preview.
            if (lastSelectedIndex >= 0 && lastSelectedIndex < photos.size()) {
                showPreview(lastSelectedIndex);
            } else if (!selectedIndices.isEmpty()) {
                lastSelectedIndex = selectedIndices.getLast();
                showPreview(lastSelectedIndex);
            }
        }

        String summary = "Moved: " + moved + ", Skipped: " + skipped + ", Failed: " + failed + ".";
        if (batch.isCancelled()) {
            summary += " Batch cancelled by duplicate policy; remaining files were not touched.";
        }
        log.info("Batch move finished. {}", summary);

        String destName = destinationDisplayName == null || destinationDisplayName.isBlank() ? "destination" : destinationDisplayName;
        if (moved > 0) {
            String movedMsg = moved == 1 ? "Moved to " + destName : moved + " photos moved to " + destName;
            showSuccessToast(movedMsg, Duration.seconds(2));
        }
        if (skipped > 0) {
            String skippedMsg = skipped == 1
                    ? "1 skipped moving to " + destName + " (already exists)"
                    : skipped + " skipped moving to " + destName + " (already exist)";
            showWarningToast(skippedMsg);
        }
        if (failed > 0) {
            String failureDetails = summary + "\n\n" + String.join("\n", failures);
            String failedMsg = failed == 1
                    ? "1 photo failed to move to " + destName
                    : failed + " photos failed to move to " + destName;
            showErrorToast(failedMsg, failureDetails);
        }

        if (onSortingChanged != null) onSortingChanged.run();
        completeSessionIfDone();
    }

    private void advanceAfterMove(List<Integer> selectedIndicesAtStart, int maxIndex, boolean single) {
        int start = single ? selectedIndicesAtStart.get(0) : maxIndex;
        int next = nextUnprocessedAfter(start);
        if (next < 0) {
            next = firstUnprocessedBefore(start);
        }
        if (next >= 0) {
            selectSingle(next);
            scrollToIndex(next);
        } else {
            clearSelection(true);
            updateMoveControlsState();
        }
    }

    private int nextUnprocessedFrom(int startExclusive, int direction) {
        if (photos.isEmpty()) return -1;
        int i = startExclusive + direction;
        while (i >= 0 && i < photos.size()) {
            if (!isProcessed(i)) return i;
            i += direction;
        }
        return -1;
    }

    private int nextUnprocessedAfter(int index) {
        for (int i = index + 1; i < photos.size(); i++) {
            if (!isProcessed(i)) return i;
        }
        return -1;
    }

    private int firstUnprocessedBefore(int index) {
        for (int i = index - 1; i >= 0; i--) {
            if (!isProcessed(i)) return i;
        }
        return -1;
    }
    private void showPreview(int index) {
        if (index < 0 || index >= photos.size()) {
            clearPreview();
            return;
        }
        Photo photo = photos.get(index);
        previewNameLabel.setText("Filename: " + photo.getFileName());
        previewSizeLabel.setText("Size: " + formatSize(photo.getSizeBytes()));
        previewModifiedLabel.setText("Modified: " + (photo.getModifiedAt() != null ? DATE_FORMAT.format(photo.getModifiedAt()) : "-"));
        previewDimensionsLabel.setText("Dimensions: loading...");
        loadDimensionsAsync(photo, index);

        if (currentPreviewImage != null) {
            previewImageView.setImage(null);
            currentPreviewImage = null;
        }

        String uri = photo.getPath().toUri().toString();
        Image image = new Image(uri, 1600, 1600, true, true, true);
        currentPreviewImage = image;
        previewImageView.setImage(image);
        previewImageView.setVisible(true);
        previewPlaceholder.setVisible(false);

        image.errorProperty().addListener((obs, wasErr, isErr) -> {
            if (isErr && currentPreviewImage == image) {
                showPreviewError(photo);
            }
        });
        image.widthProperty().addListener((obs, oldW, newW) -> {
            if (currentPreviewImage == image) updateDimensionsLabel(image);
        });
        image.heightProperty().addListener((obs, oldH, newH) -> {
            if (currentPreviewImage == image) updateDimensionsLabel(image);
        });
        if (image.getProgress() >= 1.0) {
            updateDimensionsLabel(image);
        }
        if (image.isError()) {
            showPreviewError(photo);
        }
    }

    private void updateDimensionsLabel(Image image) {
        if (image.isError()) {
            previewDimensionsLabel.setText("Dimensions: unavailable");
            return;
        }
        double w = image.getWidth();
        double h = image.getHeight();
        if (w > 0 && h > 0) {
            String current = previewDimensionsLabel.getText();
            if (current == null || !current.matches("Dimensions: \\d+ x \\d+")) {
                previewDimensionsLabel.setText("Dimensions: " + (int) w + " x " + (int) h);
            }
        }
    }

    private void loadDimensionsAsync(Photo photo, int selectedIndex) {
        Task<String> task = new Task<>() {
            @Override
            protected String call() {
                String name = photo.getFileName().toLowerCase();
                String suffix = name.contains(".") ? name.substring(name.lastIndexOf('.') + 1) : "";
                Iterator<ImageReader> readers = ImageIO.getImageReadersBySuffix(suffix);
                while (readers.hasNext()) {
                    ImageReader reader = readers.next();
                    try (ImageInputStream in = ImageIO.createImageInputStream(photo.getPath().toFile())) {
                        if (in == null) continue;
                        reader.setInput(in, true, true);
                        int w = reader.getWidth(0);
                        int h = reader.getHeight(0);
                        return w + " x " + h;
                    } catch (IOException ignored) {
                    } finally {
                        reader.dispose();
                    }
                }
                return null;
            }
        };
        task.setOnSucceeded(e -> {
            if (lastSelectedIndex == selectedIndex && task.getValue() != null) {
                previewDimensionsLabel.setText("Dimensions: " + task.getValue());
            } else if (lastSelectedIndex == selectedIndex && task.getValue() == null
                    && "Dimensions: loading...".equals(previewDimensionsLabel.getText())) {
                previewDimensionsLabel.setText("Dimensions: unavailable");
            }
        });
        task.setOnFailed(e -> {
            if (lastSelectedIndex == selectedIndex && "Dimensions: loading...".equals(previewDimensionsLabel.getText())) {
                previewDimensionsLabel.setText("Dimensions: unavailable");
            }
        });
        Thread t = new Thread(task, "photo-dimensions");
        t.setDaemon(true);
        t.start();
    }

    private void showPreviewError(Photo photo) {
        previewImageView.setVisible(false);
        previewPlaceholder.setText("Unable to preview this image.");
        previewPlaceholder.setVisible(true);
        previewDimensionsLabel.setText("Dimensions: unavailable");
        photo.setUnreadable(true);
        int idx = photos.indexOf(photo);
        if (idx >= 0 && idx < cells.size()) {
            VBox cell = cells.get(idx);
            StackPane holder = (StackPane) cell.getChildren().get(0);
            ImageView iv = (ImageView) holder.getChildren().get(0);
            Label err = (Label) holder.getChildren().get(1);
            markUnreadable(photo, iv, err);
        }
    }

    private void clearPreview() {
        if (currentPreviewImage != null) {
            previewImageView.setImage(null);
            currentPreviewImage = null;
        }
        previewImageView.setVisible(false);
        previewPlaceholder.setText("Select a photo to preview.");
        previewPlaceholder.setVisible(true);
        previewNameLabel.setText("Filename: -");
        previewSizeLabel.setText("Size: -");
        previewDimensionsLabel.setText("Dimensions: -");
        previewModifiedLabel.setText("Modified: -");
    }

    @FXML
    private void handlePrevious() {
        navigate(-1);
    }

    @FXML
    private void handleNext() {
        navigate(1);
    }

    private void navigate(int delta) {
        if (photos.isEmpty()) return;
        boolean showProcessed = hideProcessedCheck != null && !hideProcessedCheck.isSelected();
        int base = lastSelectedIndex >= 0 ? lastSelectedIndex : (delta > 0 ? -1 : photos.size());
        int next = base + delta;
        while (next >= 0 && next < photos.size()) {
            if (showProcessed || !isProcessed(next)) {
                selectSingle(next);
                scrollToIndex(next);
                return;
            }
            next += delta;
        }
    }

    private void scrollToIndex(int index) {
        if (index < 0 || index >= cells.size() || gridScrollPane == null) return;
        VBox cell = cells.get(index);
        Platform.runLater(() -> {
            double contentHeight = thumbnailGrid.getBoundsInLocal().getHeight();
            double viewportHeight = gridScrollPane.getViewportBounds().getHeight();
            if (contentHeight <= viewportHeight) return;
            double cellY = cell.getBoundsInParent().getMinY();
            double target = cellY / (contentHeight - viewportHeight);
            gridScrollPane.setVvalue(Math.max(0, Math.min(1, target)));
        });
    }

    private void handleKeyPressed(KeyEvent event) {
        if (radialMenuController.isOpen()) {
            // The menu's scene-level filter normally gets these first; this is a safety net.
            return;
        }
        if (RadialMenuConfig.ACTIVATION_KEY.equals(event.getCode().name())) {
            if (!isTextEntryFocused()) {
                double[] point = activationPoint();
                openRadialMenu(point[0], point[1]);
                event.consume();
            }
            return;
        }
        if (event.getCode() == KeyCode.LEFT) {
            handlePrevious();
            event.consume();
        } else if (event.getCode() == KeyCode.RIGHT) {
            handleNext();
            event.consume();
        } else if (event.getCode() == KeyCode.A && event.isControlDown()) {
            selectAll();
            event.consume();
        }
    }

    private boolean isTextEntryFocused() {
        Scene scene = rootPane.getScene();
        if (scene == null) return false;
        Node focusOwner = scene.getFocusOwner();
        return focusOwner instanceof TextInputControl || focusOwner instanceof ComboBoxBase;
    }

    private void trackPointer(MouseEvent event) {
        lastMouseSceneX = event.getSceneX();
        lastMouseSceneY = event.getSceneY();
        hasMousePosition = true;
    }

    private double[] activationPoint() {
        if (hasMousePosition) {
            return new double[]{lastMouseSceneX, lastMouseSceneY};
        }
        var center = rootPane.localToScene(rootPane.getWidth() / 2, rootPane.getHeight() / 2);
        return new double[]{center.getX(), center.getY()};
    }

    private void openRadialMenu(double sceneX, double sceneY) {
        if (radialMenuController.isOpen()) return;
        if (overlay == null) {
            log.warn("Cannot open radial menu: overlay has not been provided");
            showWarningToast("The radial menu is not available yet.");
            return;
        }
        if (moveInProgress) {
            showWarningToast("A move is already in progress.");
            return;
        }
        if (selectedIndices.isEmpty()) {
            showWarningToast("Select a photo first");
            return;
        }
        List<Integer> selected = getSelectedUnprocessedIndices();
        if (selected.isEmpty()) {
            showWarningToast("The selected photos are already processed.");
            return;
        }

        List<RadialSlot> slots = RadialSlotBuilder.build(activeDestinations);
        boolean confirmOnKey = confirmOnKeyCheck != null && confirmOnKeyCheck.isSelected();
        radialMenuController.open(sceneX, sceneY, slots, selected.size(), confirmOnKey,
                this::handleRadialDestination, () -> {
                    // Nothing else to do; focus restoration is handled by the menu controller.
                });
    }

    private void handleRadialDestination(RadialSlot slot) {
        Destination destination = activeDestinations.stream()
                .filter(Destination::isActive)
                .filter(candidate -> Objects.equals(candidate.getPosition(), slot.position()))
                .min(Comparator.comparingInt(Destination::getId))
                .orElse(null);
        if (destination == null) {
            showWarningToast("That destination is no longer available.");
            return;
        }
        moveSelectionTo(destination);
    }

    private String formatSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        double kb = bytes / 1024.0;
        if (kb < 1024) return String.format("%.1f KB", kb);
        double mb = kb / 1024.0;
        if (mb < 1024) return String.format("%.1f MB", mb);
        double gb = mb / 1024.0;
        return String.format("%.2f GB", gb);
    }

    private void showError(String title, String message, Throwable ex) {
        log.error("{}: {}", title, message, ex);
        if (toastManager != null) {
            toastManager.showError(title, () -> showDetailsDialog(title, message));
        } else {
            showDetailsDialog(title, message);
        }
    }

    private void showDetailsDialog(String title, String details) {
        Alert alert = new Alert(Alert.AlertType.ERROR);
        alert.setTitle("Error Details");
        alert.setHeaderText(title);
        alert.setContentText(details);
        alert.setResizable(true);
        alert.getDialogPane().setPrefWidth(640);
        alert.showAndWait();
    }

    private void showErrorToast(String message, String details) {
        if (toastManager != null) {
            toastManager.showError(message, details == null ? null : () -> showDetailsDialog(message, details));
        } else {
            showDetailsDialog(message, details);
        }
    }

    private void showWarningToast(String message) {
        if (toastManager != null) {
            toastManager.showWarning(message);
        } else {
            log.warn(message);
        }
    }

    private void showSuccessToast(String message, Duration duration) {
        if (toastManager != null) {
            toastManager.showSuccess(message, duration);
        }
    }

    private void showInfo(String title, String message) {
        // Non-blocking: convert informational flow messages to toast.
        if (toastManager != null) {
            toastManager.showSuccess(message, Duration.seconds(4));
        } else {
            Alert alert = new Alert(Alert.AlertType.INFORMATION);
            alert.setTitle(title);
            alert.setHeaderText(null);
            alert.setContentText(message);
            alert.showAndWait();
        }
    }
}
