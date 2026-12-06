package spikes.win;

import com.sun.jna.platform.win32.WinDef.HWND;
import spikes.shell.ShellSelection;

import java.util.HashSet;
import java.util.Set;

/** Opens a new Explorer window for a test scenario and closes only that window afterwards. */
public final class ExplorerLauncher {
    private ExplorerLauncher() {
    }

    private static Set<Long> snapshot() {
        Set<Long> before = new HashSet<>();
        for (ShellSelection.WindowInfo w : ExplorerControl.windows()) {
            before.add(w.hwnd());
        }
        return before;
    }

    public static ShellSelection.WindowInfo openFolder(String path) {
        Set<Long> before = snapshot();
        launch(path);
        String wanted = ExplorerControl.normalize(path);
        String name = PathSupport.leaf(path);
        ShellSelection.WindowInfo found = waitFor(before, wanted, name, 10_000);
        if (found == null) {
            // Explorer may have reused an existing window instead of creating one.
            found = findAny(wanted, name);
        }
        return found;
    }

    public static ShellSelection.WindowInfo openSelect(String file) {
        Set<Long> before = snapshot();
        launch("/select," + file);
        String parent = ExplorerControl.normalize(PathSupport.parent(file));
        ShellSelection.WindowInfo found = waitFor(before, parent, PathSupport.leaf(parent), 10_000);
        if (found == null) {
            found = findAny(parent, PathSupport.leaf(parent));
        }
        return found;
    }

    /** For shell: namespaces where there is no file URL; matches the new window by title. */
    public static ShellSelection.WindowInfo openNamespace(String arg, String expectedName) {
        Set<Long> before = snapshot();
        launch(arg);
        ShellSelection.WindowInfo found = waitFor(before, null, expectedName, 10_000);
        if (found == null) {
            found = findAny(null, expectedName);
        }
        return found;
    }

    /** Opens an arbitrary shell location and returns whichever window appeared. */
    public static ShellSelection.WindowInfo openAnyNew(String arg) {
        return openAnyNew(arg, 10_000);
    }

    public static ShellSelection.WindowInfo openAnyNew(String arg, long timeoutMs) {
        Set<Long> before = snapshot();
        launch(arg);
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            ExplorerControl.sleep(300);
            for (ShellSelection.WindowInfo w : ExplorerControl.windows()) {
                if (!before.contains(w.hwnd())) {
                    ExplorerControl.sleep(500);
                    return w;
                }
            }
        }
        return null;
    }

    private static ShellSelection.WindowInfo waitFor(Set<Long> before, String wantedUrl, String name, long timeoutMs) {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            ExplorerControl.sleep(300);
            for (ShellSelection.WindowInfo w : ExplorerControl.windows()) {
                if (before.contains(w.hwnd())) {
                    continue;
                }
                if (wantedUrl != null && ExplorerControl.normalizeUrl(w.locationUrl()).equals(wantedUrl)) {
                    ExplorerControl.sleep(500);
                    return w;
                }
                if (name != null && w.locationName().equals(name)) {
                    ExplorerControl.sleep(500);
                    return w;
                }
            }
        }
        return null;
    }

    private static ShellSelection.WindowInfo findAny(String wantedUrl, String name) {
        for (ShellSelection.WindowInfo w : ExplorerControl.windows()) {
            if (wantedUrl != null && ExplorerControl.normalizeUrl(w.locationUrl()).equals(wantedUrl)) {
                return w;
            }
            if (name != null && w.locationName().equals(name)) {
                return w;
            }
        }
        return null;
    }

    private static void launch(String arg) {
        try {
            new ProcessBuilder("explorer.exe", arg).start();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    public static void close(long hwnd) {
        HWND h = Win32.hwnd(hwnd);
        if (h != null) {
            ExplorerControl.close(h);
        }
    }

    private static final class PathSupport {
        static String parent(String file) {
            int i = file.lastIndexOf('\\');
            return i > 0 ? file.substring(0, i) : file;
        }

        static String leaf(String path) {
            int i = path.lastIndexOf('\\');
            String s = i >= 0 ? path.substring(i + 1) : path;
            return s.endsWith(":") ? s + "\\" : s;
        }
    }
}
