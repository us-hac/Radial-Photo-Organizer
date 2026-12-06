package spikes.shell;

import com.sun.jna.platform.win32.WinDef.HWND;
import spikes.win.ExplorerControl;
import spikes.win.ExplorerLauncher;
import spikes.win.Win32;

import java.nio.file.Files;
import java.nio.file.Path;

/** Retries for the scenario cases that needed launcher/URL-decoding fixes. */
public final class ScenarioProbe2 {
    private static final String ROOT = "C:\\dev\\spike-testdata";

    public static void main(String[] args) {
        folderCase("unicode-folder", ROOT + "\\unicode\\caf\u00e9 cr\u00e8me", 6);
        folderCase("spaces-folder", ROOT + "\\spaces\\my holiday photos", 6);
        folderCase("long-item-name", ROOT + "\\longfile", 1);
        quickAccess();
        search();
    }

    private static void folderCase(String name, String folder, int expected) {
        HWND original = Win32.foreground();
        ShellSelection.WindowInfo target = null;
        try {
            target = ExplorerLauncher.openFolder(folder);
            if (target == null) {
                emitError(name, "could not open folder");
                return;
            }
            int count = selectAllAndRead(target.hwnd(), original);
            String pathSample = "";
            try (ShellSelection s = new ShellSelection()) {
                var r = s.selectionForActive(target.hwnd());
                if (!r.items().isEmpty()) {
                    pathSample = r.items().get(0).path();
                }
            }
            report(name, target.hwnd(), count == expected, count, "expected " + expected
                    + " firstPathLen=" + pathSample.length());
        } finally {
            if (target != null) {
                ExplorerLauncher.close(target.hwnd());
            }
            ExplorerControl.focus(original);
        }
    }

    private static void quickAccess() {
        HWND original = Win32.foreground();
        ShellSelection.WindowInfo target = null;
        try {
            target = ExplorerLauncher.openAnyNew("shell:::{679f85cb-0220-4080-b29b-5540cc05aab6}");
            if (target == null) {
                emitError("quick-access-clsid", "no window appeared");
                return;
            }
            try (ShellSelection s = new ShellSelection()) {
                var r = s.selectionForActive(target.hwnd());
                report("quick-access-clsid", target.hwnd(), r.error() == null, r.items().size(),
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

    private static void search() {
        HWND original = Win32.foreground();
        ShellSelection.WindowInfo target = null;
        try {
            target = ExplorerLauncher.openAnyNew("search-ms:query=*.png&crumb=location:C%3A%5Cdev%5Cspike-testdata");
            if (target == null) {
                emitError("search-results", "no window appeared");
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
        try (ShellSelection s = new ShellSelection()) {
            return s.selectionForActive(hwnd).items().size();
        }
    }

    private static String firstFile(String folder) {
        try (var stream = Files.list(Path.of(folder))) {
            return stream.filter(Files::isRegularFile).map(Path::toString).sorted().findFirst().orElse(null);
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
