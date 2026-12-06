package spikes.shell;

import com.sun.jna.platform.win32.User32;
import com.sun.jna.platform.win32.WinDef.HWND;
import spikes.win.ExplorerControl;
import spikes.win.ExplorerLauncher;
import spikes.win.Keys;
import spikes.win.Win32;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Opens the Explorer context menu for a 10-file selection and holds it open, so an external UI
 * Automation step can invoke the "RadialSpike" verb without keyboard type-ahead (Windows 11 uses a
 * XAML context menu where type-ahead does not work).
 */
public final class VerbMenuProbe {
    private static final int VK_F10 = 0x79;
    private static final Path FLAG = Path.of("results", "menu-open.flag");

    public static void main(String[] args) throws Exception {
        long holdMs = 12_000;
        for (String a : args) {
            if (a.startsWith("--hold-ms=")) {
                holdMs = Long.parseLong(a.substring("--hold-ms=".length()));
            }
        }
        HWND original = Win32.foreground();
        HWND explorer = null;
        try {
            Files.deleteIfExists(FLAG);
            ShellSelection.WindowInfo window = ExplorerLauncher.openFolder("C:\\dev\\spike-testdata\\ten");
            if (window == null) {
                System.out.println("{\"error\":\"no explorer window\"}");
                return;
            }
            explorer = Win32.hwnd(window.hwnd());
            boolean ready = ExplorerControl.focus(explorer)
                    && ExplorerControl.clickItemsAreaIfFocused(explorer)
                    && ExplorerControl.selectAllIfFocused(explorer);
            int selected;
            try (ShellSelection s = new ShellSelection()) {
                selected = s.selectionForActive(window.hwnd()).items().size();
            }
            System.out.println("{\"menu-probe\":\"setup\",\"selected\":" + selected + ",\"ready\":" + ready + "}");
            if (!ready || selected != 10) {
                return;
            }
            Keys.press(0x5D); // VK_APPS context-menu key
            ExplorerControl.sleep(1200);
            List<String> popups = popups(Win32.pidOf(explorer));
            System.out.println("{\"menu-probe\":\"menu-windows\":" + popups.size()
                    + ",\"foreground\":\"" + Win32.className(Win32.foreground()) + "\""
                    + ",\"classes\":" + popups + "}");
            Files.writeString(FLAG, Long.toString(System.currentTimeMillis()));
            ExplorerControl.sleep(holdMs);
        } finally {
            Files.deleteIfExists(FLAG);
            Keys.press(Keys.VK_ESCAPE);
            if (explorer != null) {
                ExplorerLauncher.close(Win32.handle(explorer));
            }
            Keys.releaseModifiers();
            ExplorerControl.focus(original);
            System.out.println("{\"menu-probe\":\"done\"}");
        }
    }

    private static List<String> popups(int explorerPid) {
        List<String> found = new ArrayList<>();
        User32.INSTANCE.EnumWindows((hwnd, data) -> {
            if (!User32.INSTANCE.IsWindowVisible(hwnd)) {
                return true;
            }
            String cls = Win32.className(hwnd);
            boolean menuClass = "#32768".equals(cls) || cls.contains("Popup") || cls.contains("Xaml")
                    || cls.contains("CoreWindow");
            if (menuClass || (explorerPid != 0 && Win32.pidOf(hwnd) == explorerPid)) {
                String title = Win32.title(hwnd);
                found.add(cls + (title.isEmpty() ? "" : ":" + title));
            }
            return true;
        }, null);
        return found;
    }
}
