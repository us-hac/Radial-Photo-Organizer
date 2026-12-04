# Radial Photo Organizer

Desktop photo browser and organizer. Milestone 3 adds the **radial destination menu**: select photos, right-click or press Space, then pick a destination with keyboard or mouse. The existing Milestone 2 sorting engine performs the move.

## Requirements

- **JDK 25** (project targets Java 25)
- **Maven 3.9+ / 3.10+**
- **Windows 10/11** (JavaFX dependencies use Windows classifiers)

## Build, test, and run

From the project root (`C:\dev\RadialPhotoOrganizer`):

```powershell
mvn clean package
mvn test
mvn javafx:run
```

`mvn clean package` runs the JUnit 5 test suite. The JavaFX Maven plugin is configured with `--enable-native-access=ALL-UNNAMED` to silence JDK 25 native-access warnings from JavaFX/SQLite.

## Pinned stable dependencies

All dependencies are pinned to stable Maven Central releases (no alpha/milestone/EA):

| Dependency | Version | Purpose |
|---|---:|---|
| JavaFX (`controls`, `fxml`, `graphics`, win) | 27.0.1 | UI |
| Xerial SQLite JDBC | 3.54.1.0 | Persistence |
| SLF4J API | 2.0.20 | Logging API |
| Logback Classic | 1.5.38 | Logging implementation |
| JUnit Jupiter | 5.14.5 | Unit tests |
| javafx-maven-plugin | 0.0.8 | `javafx:run` |
| maven-compiler-plugin | 3.14.0 | Java 25 compilation |
| maven-surefire-plugin | 3.5.6 | JUnit 5 test execution |

## Project structure

```
com/radialorganizer/
  Main.java
  controller/   DashboardController, PhotoController, DestinationController, MainController, PlaceholderController
  manager/      PhotoManager, FolderManager
  service/      SortingService, HistoryService, MoveStrategy, DefaultMoveStrategy
  database/     DatabaseConnection, DatabaseRepository
  model/        Photo, Destination, DuplicatePolicy, SortStatus, SortMode,
                SessionStatus, SortingRecord, SortingSession, SortResult, BatchResult
  radial/       RadialMenu, RadialSegment, RadialMenuController, RadialGeometry,
                RadialMenuConfig, RadialSlot, RadialSlotBuilder, DestinationPositions
resources/
  fxml/  css/  images/  themes/  logback.xml
test/
  com/radialorganizer/radial/RadialGeometryTest.java
  com/radialorganizer/radial/RadialSlotBuilderTest.java
  com/radialorganizer/radial/DestinationPositionsTest.java
  com/radialorganizer/service/SortingServiceTest.java
```

UI (FXML/controllers), business logic (managers/services), and database access (database/repository) are kept separate. `RadialGeometry`, `RadialSlotBuilder` and `DestinationPositions` are pure Java with no JavaFX imports. `RadialMenu` is a JavaFX view only; `RadialMenuController` owns input/state; `PhotoController` supplies slots and calls the shared move flow.

## Milestone 3 features

- **Radial menu**: four fixed donut slots (Top = W/↑, Right = D/→, Bottom = S/↓, Left = A/←), 90° segments with a small visual gap, dark semi-transparent styling and a blue highlighted segment. Centre shows the photo count, the highlighted destination's display name and "Esc to cancel". Missing destinations show dimmed "Empty" slots.
- **Open at the pointer**: right-click a thumbnail grid/preview or press **Space**. The ring is clamped inside the window near edges without moving the real pointer. Space is ignored while a text field or combo box has focus. Right-clicking an unselected thumbnail selects only it; right-clicking an already selected thumbnail keeps the multi-selection. The native context menu is suppressed.
- **Input**: W/A/S/D and arrow keys highlight; Enter confirms; Esc/right-click/left-click outside cancels; mouse hover uses angle/distance hit-testing with a 30 px forgiveness margin and a centre dead zone. Empty slots are not selectable. A quick 3 px jitter threshold prevents accidental hover highlights, and a key press / real mouse movement takes priority in turn.
- **Capture**: while open, the menu installs scene-level event filters, so arrow keys never change the photo underneath and Enter never activates a focused toolbar control. Filters and window listeners are removed on close; the previous focus owner is restored.
- **Confirm on key press**: toolbar checkbox next to the duplicate policy. Saved as `radial_confirm_on_key` (default off) and restored at startup. When on, W/A/S/D/arrow keys confirm immediately.
- **Animations**: open fade + scale (140 ms), close fade (100 ms), highlight colour fade (80 ms). Input never waits for animations, and rapid open/close reuses the overlay safely.
- **Destination positions**: `destinations.position` is 0 Top, 1 Right, 2 Bottom, 3 Left, null = not in the menu. A one-time startup backfill assigns null/invalid/duplicate active positions to the first free slots in id order; later changes (including None) are preserved. Adding a destination claims the first free slot; the Destination Folders page has a "Menu position" combo (None/Top/Right/Bottom/Left). Taking a used slot clears the previous owner and shows a toast naming it.
- **Temporary controls removed**: the Milestone 2 destination buttons and 1-9 keys are gone. The duplicate-policy selector remains.

## Controls

| Input | Action |
|---|---|
| Right-click a thumbnail, the thumbnail grid or the preview | Open the radial menu at the pointer (selects an unselected thumbnail first) |
| `Space` | Open the radial menu at the last pointer position (ignored while a text field or combo box has focus) |
| `W` / `↑` | During the menu: highlight Top (or confirm immediately when "Confirm on key press" is on) |
| `D` / `→` | During the menu: highlight Right (or confirm immediately when "Confirm on key press" is on) |
| `S` / `↓` | During the menu: highlight Bottom (or confirm immediately when "Confirm on key press" is on) |
| `A` / `←` | During the menu: highlight Left (or confirm immediately when "Confirm on key press" is on) |
| `Enter` | Confirm the highlighted segment |
| Left-click a highlighted segment | Confirm it |
| `Esc`, right-click, or left-click outside the ring | Close the menu without moving |
| `←` / `→` (menu closed) | Previous / next photo |
| `Ctrl`+`A` (menu closed) | Select all unprocessed photos |

## Milestone 2 features

- **Core sorting engine** (`SortingService`): validates source/destination, rejects invalid moves (same folder, same file, destination-is-file), applies duplicate policy, moves files, and records history.
- **Duplicate policies**: `RENAME` (generates `name (1).ext`, `(2)`, etc., no overwrite, no batch-name collisions), `SKIP` (leaves original, records SKIPPED), `CANCEL` (stops batch; already moved files stay moved/recorded; remaining files untouched/not recorded).
- **Safe moves**: same-drive uses `Files.move` without `REPLACE_EXISTING`. Cross-drive copies to `<final>.rop-part-<uuid>` in destination, copies attributes, verifies size + SHA-256, renames temp to final name, then deletes source. On copy/verify failure, temp is cleaned up and original is preserved. `FileAlreadyExistsException` during move is treated as a conflict and re-applies policy.
- **Crash-safe history**: writes `PENDING` history row before each file operation, updates to final status after. On startup, leftover `PENDING` rows are marked `INTERRUPTED` and logged; no files are deleted/fixed automatically.
- **Temporary move UI**: Photo Organizer shows one button per active destination (temporary; replaced by radial menu in Milestone 3), keys 1-9 map to first nine destinations, duplicate-policy selector saved to settings, background Task with progress bar / "Moving X of Y", move controls disabled during batch.
- **Processed state/navigation**: moved photos are dimmed with a check badge, excluded from selection/auto-navigation; "Hide processed" defaults on. Skipped/failed photos remain unprocessed/selected. Auto-advance selects next unprocessed photo after moved item (or wraps before), with all-failed/no-advance and completion summary behavior.
- **Sessions**: `sorting_sessions` row created when a source folder is chosen; marked `COMPLETED` when no unprocessed photos remain.
- **Dashboard**: real destination count, current source folder, total organized (SUCCESS rows), successful/failed counts, and last 5 operations.
- **Logging**: SLF4J + Logback rolling file under `%APPDATA%\RadialPhotoOrganizer\logs\` plus console. Stack traces go to logs; UI shows plain-language errors.

## Database

SQLite DB: `%APPDATA%\RadialPhotoOrganizer\app.db`. Tables are created with `CREATE TABLE IF NOT EXISTS` only; existing data is never altered/dropped.

- `destinations` - destination folders (Milestone 1).
- `settings` - app settings, including `last_source_folder`, `duplicate_policy` (`RENAME` default), `radial_confirm_on_key` (`false` default) and `radial_positions_backfilled` (one-time backfill marker).
- `sorting_sessions` - session id, source folder, started/completed timestamps, status (`IN_PROGRESS`, `COMPLETED`).
- `sorting_history` - per-file record with source/destination/original/final names, timestamp, status (`PENDING`, `SUCCESS`, `FAILED`, `SKIPPED`, `INTERRUPTED`), mode (`STANDALONE`), error message. Index on `timestamp`.

All DB access uses parameterized queries and runs off the JavaFX UI thread.

## Notes / limitations

- **Radial menu slots**: the menu has four fixed slots; only active destinations with a valid, unique `position` appear. Extra destinations stay in the Destination Folders list but are not shown in the menu.
- **No undo UI**: Milestone 5. History records include fields needed for undo (source/destination/original/final/timestamp/status).
- **Read-only image loading**: image files are not modified/re-encoded/overwritten; only moved. Preview image reference is released before moving a selected photo.
- **Windows file locks**: if a file is locked/inaccessible, move fails gracefully with FAILED status/readable message; app keeps running.
- **Cross-drive real-device test**: automated tests force the copy/verify path via a `MoveStrategy` and simulate copy/checksum failure. Real USB/second-drive verification should be done manually.
- **No module-info**: classpath mode is used to avoid module-path friction.
