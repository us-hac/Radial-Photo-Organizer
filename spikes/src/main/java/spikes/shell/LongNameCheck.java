package spikes.shell;

import com.sun.jna.platform.win32.WinDef.HWND;
import spikes.win.ExplorerControl;
import spikes.win.ExplorerLauncher;
import spikes.win.Win32;

/** Prints exactly what is selected in the long-filename folder. */
public final class LongNameCheck {
    public static void main(String[] args) {
        HWND original = Win32.foreground();
        ShellSelection.WindowInfo target = null;
        try {
            target = ExplorerLauncher.openFolder("C:\\dev\\spike-testdata\\longfile");
            if (target == null) {
                System.out.println("not opened");
                return;
            }
            System.out.println("opened hwnd=" + target.hwnd() + " url=" + target.locationUrl()
                    + " name=" + target.locationName());
            HWND h = Win32.hwnd(target.hwnd());
            System.out.println("focus=" + ExplorerControl.focus(h));
            boolean clicked = ExplorerControl.clickItemsAreaIfFocused(h);
            System.out.println("clicked=" + clicked);
            System.out.println("selectAll=" + ExplorerControl.selectAllIfFocused(h));
            ExplorerControl.focus(original);
            ExplorerControl.sleep(500);
            try (ShellSelection s = new ShellSelection()) {
                var r = s.selectionForActive(target.hwnd());
                System.out.println("count=" + r.items().size() + " err=" + r.error());
                r.items().forEach(i -> System.out.println("  len=" + i.path().length() + " path=" + i.path()));
            }
        } finally {
            if (target != null) {
                ExplorerLauncher.close(target.hwnd());
            }
            ExplorerControl.focus(original);
        }
    }
}
