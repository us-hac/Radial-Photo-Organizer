package com.radialorganizer.controller;

import com.radialorganizer.manager.PhotoManager;
import com.radialorganizer.model.Photo;
import javafx.application.Platform;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.geometry.Pos;
import javafx.scene.control.Alert;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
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

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

public class PhotoController {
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

    private final PhotoManager photoManager;
    private final List<Photo> photos = new ArrayList<>();
    private final List<VBox> cells = new ArrayList<>();
    private final LinkedHashSet<Integer> selectedIndices = new LinkedHashSet<>();
    private int anchorIndex = -1;
    private int lastSelectedIndex = -1;
    private String currentSourceFolder;
    private Consumer<String> onSourceFolderChanged;
    private Image currentPreviewImage;

    public PhotoController(PhotoManager photoManager) {
        this.photoManager = photoManager;
    }

    @FXML
    private void initialize() {
        previewImageView.fitWidthProperty().bind(previewContainer.widthProperty().subtract(20));
        previewImageView.fitHeightProperty().bind(previewContainer.heightProperty().subtract(20));
        previewPlaceholder.setVisible(true);
        previewImageView.setVisible(false);
        updateSelectionStatus();

        // Adapt thumbnail columns to available width for different resolutions/scaling.
        gridScrollPane.viewportBoundsProperty().addListener((obs, oldB, newB) -> {
            double width = newB.getWidth();
            if (width > 0) {
                int cols = Math.max(2, (int) (width / (THUMBNAIL_SIZE + 40)));
                thumbnailGrid.setPrefColumns(cols);
            }
        });

        // Keyboard shortcuts: Left/Right for navigation, Ctrl+A for select all.
        rootPane.addEventFilter(KeyEvent.KEY_PRESSED, this::handleKeyPressed);
        rootPane.setFocusTraversable(true);
        rootPane.sceneProperty().addListener((obs, oldScene, newScene) -> {
            if (newScene != null) {
                Platform.runLater(rootPane::requestFocus);
            }
        });
    }

    public void setOnSourceFolderChanged(Consumer<String> onSourceFolderChanged) {
        this.onSourceFolderChanged = onSourceFolderChanged;
    }

    public String getCurrentSourceFolder() {
        return currentSourceFolder;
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
        clearSelection(false);
        clearPreview();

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
                selectSingle(0);
            }
            updateSelectionStatus();
        });
        scanTask.setOnFailed(e -> {
            emptyStateLabel.setText("Could not load the selected folder.");
            emptyStateLabel.setVisible(true);
            showError("Folder Load Failed", "The selected folder could not be scanned. Please check permissions and try again.", scanTask.getException());
        });
        Thread t = new Thread(scanTask, "photo-scan");
        t.setDaemon(true);
        t.start();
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

        StackPane imageHolder = new StackPane(imageView, errorIndicator);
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
        cell.setOnMouseClicked(event -> handleCellClick(event, index));

        loadThumbnail(photo, imageView, errorIndicator);
        return cell;
    }

    private void loadThumbnail(Photo photo, ImageView imageView, Label errorIndicator) {
        // Load at a small requested width so full-resolution images are never held in memory for the grid.
        String uri = photo.getPath().toUri().toString();
        Image image = new Image(uri, THUMBNAIL_SIZE, THUMBNAIL_SIZE, true, true, true);
        imageView.setImage(image);

        image.errorProperty().addListener((obs, wasError, isError) -> {
            if (isError) {
                markUnreadable(photo, imageView, errorIndicator);
            }
        });
        image.progressProperty().addListener((obs, oldP, newP) -> {
            if (newP.doubleValue() >= 1.0 && image.isError()) {
                markUnreadable(photo, imageView, errorIndicator);
            }
        });
        // If image failed synchronously (rare with backgroundLoading), handle it.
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
        if (event.getButton() != MouseButton.PRIMARY) {
            return;
        }
        rootPane.requestFocus();
        if (event.isShiftDown()) {
            selectRange(anchorIndex < 0 ? index : anchorIndex, index);
        } else if (event.isControlDown()) {
            toggleSelection(index);
        } else {
            selectSingle(index);
        }
        event.consume();
    }

    private void selectSingle(int index) {
        if (index < 0 || index >= photos.size()) return;
        selectedIndices.clear();
        selectedIndices.add(index);
        anchorIndex = index;
        lastSelectedIndex = index;
        refreshSelectionStyles();
        updateSelectionStatus();
        showPreview(index);
    }

    private void toggleSelection(int index) {
        if (index < 0 || index >= photos.size()) return;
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
            selectedIndices.add(i);
        }
        lastSelectedIndex = to;
        refreshSelectionStyles();
        updateSelectionStatus();
        showPreview(lastSelectedIndex);
    }

    private void selectAll() {
        if (photos.isEmpty()) return;
        selectedIndices.clear();
        for (int i = 0; i < photos.size(); i++) {
            selectedIndices.add(i);
        }
        if (lastSelectedIndex < 0) {
            lastSelectedIndex = 0;
        }
        anchorIndex = 0;
        refreshSelectionStyles();
        updateSelectionStatus();
        showPreview(lastSelectedIndex);
    }

    private void clearSelection(boolean updateUi) {
        selectedIndices.clear();
        anchorIndex = -1;
        lastSelectedIndex = -1;
        if (updateUi) {
            refreshSelectionStyles();
            updateSelectionStatus();
            clearPreview();
        }
    }

    private void refreshSelectionStyles() {
        for (int i = 0; i < cells.size(); i++) {
            VBox cell = cells.get(i);
            if (selectedIndices.contains(i)) {
                if (!cell.getStyleClass().contains("selected")) {
                    cell.getStyleClass().add("selected");
                }
            } else {
                cell.getStyleClass().remove("selected");
            }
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

        // Release previous preview image reference before loading a new one.
        if (currentPreviewImage != null) {
            previewImageView.setImage(null);
            currentPreviewImage = null;
        }

        String uri = photo.getPath().toUri().toString();
        // Load at a reasonable preview size; preserveRatio keeps aspect ratio and avoids full-res decode when possible.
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
            if (currentPreviewImage == image) {
                updateDimensionsLabel(image);
            }
        });
        image.heightProperty().addListener((obs, oldH, newH) -> {
            if (currentPreviewImage == image) {
                updateDimensionsLabel(image);
            }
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
                        // Try next reader or fall back.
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
                // Keep loading label; Image listeners may fill it in, or we mark unavailable on error.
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
        int base = lastSelectedIndex >= 0 ? lastSelectedIndex : 0;
        int next = base + delta;
        if (next < 0 || next >= photos.size()) return;
        selectSingle(next);
        scrollToIndex(next);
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
        Alert alert = new Alert(Alert.AlertType.ERROR);
        alert.setTitle("Error");
        alert.setHeaderText(title);
        alert.setContentText(message);
        alert.showAndWait();
        if (ex != null) {
            ex.printStackTrace();
        }
    }
}
