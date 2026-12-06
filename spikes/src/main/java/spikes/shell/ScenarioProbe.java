package spikes.shell;

import com.sun.jna.platform.win32.WinDef.HWND;
import spikes.win.ExplorerControl;
import spikes.win.ExplorerLauncher;
import spikes.win.Win32;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Scenario sweep for reading Explorer selections. Every case opens its own test window, reads,
 * and closes it. Selection is only added to folders this harness opened, and only while that
 * window is foreground. No file is modified.
 */
public final class ScenarioProbe {
    private static final String ROOT = "C:\\dev\\spike-testdata";

    public static void main(String[] args) {
        twoWindows();
        folderCase("mixed-types", ROOT + "\\mixed", 30, true);
        folderCase("spaces-unicode", ROOT + "\\images", 315, true);
        folderCase("no-selection", ROOT + "\\no-selection", 0, false);
        folderCase("unicode-folder", ROOT + "\\unicode\\caf\u00e9 cr\u00e8me", 1, true);
        folderCase("spaces-folder", ROOT + "\\spaces\\my holiday photos", 1, true);
        folderCase("second-volume", "Y:\\pictures", 2, true);
        longPathCase();
        namespaceCase("this-pc", "shell:MyComputerFolder", "This PC");
        namespaceCase("quick-access", "shell:Home", "Home");
        namespaceCase("libraries", "shell:Libraries", "Libraries");
        namespaceCase("desktop", "shell:Desktop", "Desktop");
        namespaceCase("onedrive-pictures", "shell:OneDrivePictures", "Pictures");
        searchCase();
    }

    private static void twoWindows() {
        HWND original = Win32.foreground();
        List<Long> opened = new ArrayList<>();
        try {
            ShellSelection.WindowInfo a = ExplorerLauncher.openSelect(firstPlainFile(ROOT + "\\images"));
            ShellSelection.WindowInfo b = ExplorerLauncher.openSelect(firstPlainFile(ROOT + "\\ten"));
            if (a == null || b == null) {
                emitError("two-windows", "could not open both windows");
                return;
            }
            opened.add(a.hwnd());
            opened.add(b.hwnd());
            int countA = selectAllAndRead(a.hwnd(), original);
            int countB = selectAllAndRead(b.hwnd(), original);
            report("two-windows", a.hwnd(), countA == 315, countA, "expected 315");
            report("two-windows-2", b.hwnd(), countB == 10, countB, "expected 10 (same HWND set)");
        } finally {
            opened.forEach(ExplorerLauncher::close);
            ExplorerControl.focus(original);
        }
    }

    private static void folderCase(String name, String folder, int expected, boolean selectAll) {
        HWND original = Win32.foreground();
        ShellSelection.WindowInfo target = null;
        try {
            String first = firstPlainFile(folder);
            target = first != null ? ExplorerLauncher.openSelect(first) : ExplorerLauncher.openFolder(folder);
            if (target == null) {
                emitError(name, "could not open folder");
                return;
            }
            int count = selectAll ? selectAllAndRead(target.hwnd(), original) : readCount(target.hwnd());
            List<String> extras = new ArrayList<>();
            if (name.equals("mixed-types")) {
                try (ShellSelection s = new ShellSelection()) {
                    var r = s.selectionForActive(target.hwnd());
                    extras.add("folders=" + r.items().stream().filter(ShellSelection.SelectedItem::folder).count());
                    extras.add("images=" + r.items().stream()
                            .filter(i -> i.name().toLowerCase().endsWith(".png")).count());
                }
            }
            if (name.equals("spaces-unicode")) {
                try (ShellSelection s = new ShellSelection()) {
                    var r = s.selectionForActive(target.hwnd());
                    long distinct = r.items().stream().map(ShellSelection.SelectedItem::path).distinct().count();
                    long missing = r.items().stream().map(i -> Path.of(i.path())).filter(p -> !Files.exists(p)).count();
                    extras.add("distinct=" + distinct);
                    extras.add("missingOnDisk=" + missing);
                }
            }
            report(name, target.hwnd(), count == expected, count,
                    "expected " + expected + (extras.isEmpty() ? "" : " " + String.join(" ", extras)));
        } finally {
            if (target != null) {
                ExplorerLauncher.close(target.hwnd());
            }
            ExplorerControl.focus(original);
        }
    }

    private static void longPathCase() {
        HWND original = Win32.foreground();
        ShellSelection.WindowInfo target = null;
        try {
            String longFile = ROOT + "\\longpath\\long-folder-segment-01-abcdefghijklm\\long-folder-segment-02-abcdefghijklm"
                    + "\\long-folder-segment-03-abcdefghijklm\\long-folder-segment-04-abcdefghijklm"
                    + "\\long-folder-segment-05-abcdefghijklm\\long-folder-segment-06-abcdefghijklm"
                    + "\\long-folder-segment-07-abcdefghijklm\\deep-image.png";
            target = ExplorerLauncher.openSelect(longFile);
            if (target == null) {
                target = ExplorerLauncher.openFolder(Path.of(longFile).getParent().toString());
            }
            if (target == null) {
                emitError("long-path", "explorer did not open the >260 char path");
                return;
            }
            int count = selectAllAndRead(target.hwnd(), original);
            report("long-path", target.hwnd(), count >= 1, count, "path length " + longFile.length()
                    + ", expected >=1");
        } finally {
            if (target != null) {
                ExplorerLauncher.close(target.hwnd());
            }
            ExplorerControl.focus(original);
        }
    }

    private static void namespaceCase(String name, String shellArg, String expectedName) {
        HWND original = Win32.foreground();
        ShellSelection.WindowInfo target = null;
        try {
            target = ExplorerLauncher.openNamespace(shellArg, expectedName);
            if (target == null) {
                emitError(name, "could not open namespace " + shellArg);
                return;
            }
            try (ShellSelection s = new ShellSelection()) {
                var r = s.selectionForActive(target.hwnd());
                boolean readable = r.error() == null || r.error().contains("ambiguous")
                        || r.error().contains("could not match");
                String firstPath = r.items().isEmpty() ? "" : r.items().get(0).path();
                report(name, target.hwnd(), readable, r.items().size(),
                        "url=" + target.locationUrl() + " name=" + target.locationName()
                                + " tab=" + r.activeTab() + " err=" + r.error()
                                + (firstPath.isEmpty() ? "" : " first=" + firstPath));
            }
        } finally {
            if (target != null) {
                ExplorerLauncher.close(target.hwnd());
            }
            ExplorerControl.focus(original);
        }
    }

    private static void searchCase() {
        HWND original = Win32.foreground();
        ShellSelection.WindowInfo target = null;
        try {
            String query = "search-ms:query=*.png&crumb=location:C%3A%5Cdev%5Cspike-testdata";
            target = ExplorerLauncher.openNamespace(query, "Search Results");
            if (target == null) {
                emitError("search-results", "could not open search-ms window");
                return;
            }
            try (ShellSelection s = new ShellSelection()) {
                var r = s.selectionForActive(target.hwnd());
                report("search-results", target.hwnd(), r.error() == null, r.items().size(),
                        "url=" + target.locationUrl() + " name=" + target.locationName()
                                + " tab=" + r.activeTab() + " err=" + r.error());
            }
        } finally {
            if (target != null) {
                ExplorerLauncher.close(target.hwnd());
            }
            ExplorerControl.focus(original);
        }
    }

    private static int selectAllAndRead(long hwnd, HWND original) {
        HWND h = Win32.hwnd(hwnd);
        if (!ExplorerControl.focus(h)) {
            return -1;
        }
        boolean clicked = ExplorerControl.clickItemsAreaIfFocused(h);
        boolean ok = clicked && ExplorerControl.selectAllIfFocused(h);
        ExplorerControl.focus(original);
        if (!ok) {
            return -2;
        }
        ExplorerControl.sleep(400);
        return readCount(hwnd);
    }

    private static int readCount(long hwnd) {
        try (ShellSelection s = new ShellSelection()) {
            return s.selectionForActive(hwnd).items().size();
        }
    }

    private static String firstPlainFile(String folder) {
        try (var stream = Files.list(Path.of(folder))) {
            return stream.filter(Files::isRegularFile)
                    .map(Path::toString)
                    .filter(p -> Path.of(p).getFileName().toString().matches("[A-Za-z0-9._-]+"))
                    .sorted()
                    .findFirst()
                    .orElseGet(() -> {
                        try (var s2 = Files.list(Path.of(folder))) {
                            return s2.filter(Files::isRegularFile).map(Path::toString).sorted().findFirst().orElse(null);
                        } catch (Exception e) {
                            return null;
                        }
                    });
        } catch (Exception e) {
            return null;
        }
    }

    private static void report(String name, long hwnd, boolean pass, int count, String note) {
        System.out.println("{\"case\":\"" + name + "\",\"hwnd\":" + hwnd
                + ",\"pass\":" + pass + ",\"selected\":" + count
                + ",\"note\":\"" + Json.escape(note) + "\"}");
    }

    private static void emitError(String name, String message) {
        System.out.println("{\"case\":\"" + name + "\",\"pass\":false,\"error\":\""
                + Json.escape(message) + "\"}");
    }
}
