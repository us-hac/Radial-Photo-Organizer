# Radial Photo Organizer

Milestone 1: **Project Foundation** — a working desktop photo browser with destination folder management, SQLite persistence, and a dark-themed JavaFX UI.

This milestone intentionally does **not** include: radial menu, file moving, history, undo, global hooks, or Explorer integration.

## Requirements

- **JDK 25** (installed; project targets Java 25)
- **Maven 3.10+**
- **Windows 10/11** (current build uses Windows JavaFX classifiers)

## Build and run

From the project root (`C:\dev\RadialPhotoOrganizer`):

```powershell
mvn clean package
mvn javafx:run
```

The app opens with a dark theme, sidebar navigation, and the Dashboard page.

## Pinned stable dependencies

All dependencies are pinned to stable Maven Central releases (no alpha/milestone/EA):

| Dependency | Version |
|---|---:|
| JavaFX (`controls`, `fxml`, `graphics`) | 27.0.1 |
| Xerial SQLite JDBC | 3.54.1.0 |
| javafx-maven-plugin | 0.0.8 |

`maven.compiler.release` is set to **25**.

## Project structure

```
com/radialorganizer/
  Main.java
  controller/   DashboardController, PhotoController, DestinationController, MainController, PlaceholderController
  manager/      PhotoManager, FolderManager
  database/     DatabaseConnection, DatabaseRepository
  model/        Photo, Destination
resources/
  fxml/  css/  images/  themes/
```

UI (FXML/controllers), business logic (managers), and database access (database/repository) are kept separate.

## Milestone 1 features

- **Sidebar navigation**: Dashboard, Photo Organizer, Destination Folders, and placeholder pages for Sorting History, Shortcut Manager, Appearance, Settings.
- **Destination folders**: Add (directory chooser + display name), rename, change path, remove. Remove only deletes the app record; real folders/files are never deleted. Paths are validated, duplicates rejected, and data persists in SQLite.
- **Photo Organizer**: Select a source folder (works with internal/external/USB drives), non-recursive scan for JPG/JPEG/PNG/GIF/BMP/WebP extensions, async thumbnail loading with requested image size, large preview with filename/size/dimensions/modified date, prev/next buttons and Left/Right keys.
- **Selection**: Single click, Ctrl+click, Shift+click range, Ctrl+A. Multi-selection shows "N selected" and previews the most recently selected photo.
- **Dashboard**: Real destination count and current source folder; placeholders for future organization stats.
- **Database**: SQLite at `%APPDATA%\RadialPhotoOrganizer\app.db`, created on startup with `destinations` and `settings` tables. Parameterized queries only.

## Notes

- **Read-only image access**: Milestone 1 never modifies, moves, or deletes photo files.
- **WebP**: `.webp` files are scanned. If the runtime cannot decode a WebP image, it is treated as unreadable and shown with an error indicator instead of crashing. TwelveMonkeys ImageIO WebP was not added because JavaFX `Image` does not natively consume ImageIO plugins; a conversion bridge can be added in a later milestone if needed.
- **Native-access warnings**: On JDK 25 you may see native-access warnings from JavaFX/SQLite. These are JVM warnings, not application errors. They can be silenced by configuring JVM options for `javafx-maven-plugin` if desired.
- **No module-info**: Plain classpath is used for Milestone 1 to avoid module-path friction.
