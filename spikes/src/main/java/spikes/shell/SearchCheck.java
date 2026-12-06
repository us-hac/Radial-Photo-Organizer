package spikes.shell;

import com.sun.jna.platform.win32.WinDef.HWND;
import spikes.win.ExplorerControl;
import spikes.win.ExplorerLauncher;
import spikes.win.Win32;

/** Opens a search-ms window, selects all results, and reads them back. */
public final class SearchCheck {
    public static void main(String[] args) {
        HWND original = Win32.foreground();
        ShellSelection.WindowInfo target = null;
        try {
            target = ExplorerLauncher.openAnyNew(
                    "\"search-ms:query=*.png&crumb=location:C%3A%5Cdev%5Cspike-testdata\"", 30_000);
            if (target == null) {
                System.out.println("no search window");
                return;
            }
            System.out.println("hwnd=" + target.hwnd() + " name='" + target.locationName()
                    + "' url='" + target.locationUrl() + "'");
            HWND h = Win32.hwnd(target.hwnd());
            System.out.println("focus=" + ExplorerControl.focus(h)
                    + " clicked=" + ExplorerControl.clickItemsAreaIfFocused(h)
                    + " selectAll=" + ExplorerControl.selectAllIfFocused(h));
            ExplorerControl.focus(original);
            ExplorerControl.sleep(800);
            try (ShellSelection s = new ShellSelection()) {
                var r = s.selectionForActive(target.hwnd());
                System.out.println("count=" + r.items().size() + " err=" + r.error());
                r.items().stream().limit(3).forEach(i -> System.out.println("  " + i.path()));
            }
        } finally {
            if (target != null) {
                ExplorerLauncher.close(target.hwnd());
            }
            ExplorerControl.focus(original);
        }
    }
}
