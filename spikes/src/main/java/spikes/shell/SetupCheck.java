package spikes.shell;

import com.sun.jna.platform.win32.WinDef.HWND;
import spikes.win.ExplorerControl;
import spikes.win.Win32;

import java.util.List;

public final class SetupCheck {
    public static void main(String[] args) {
        HWND original = Win32.foreground();
        try {
            List<ShellSelection.WindowInfo> windows = ExplorerControl.windows();
            System.out.println("explorer windows=" + windows.size());
            for (ShellSelection.WindowInfo w : windows) {
                System.out.println("  " + w);
            }
            String path = args.length > 0 ? args[0] : "C:\\dev\\spike-testdata\\images";
            ShellSelection.WindowInfo target = ExplorerControl.findByPath(path);
            if (target == null) {
                System.out.println("target not found: " + path);
                return;
            }
            HWND hwnd = Win32.hwnd(target.hwnd());
            System.out.println("focus=" + ExplorerControl.focus(hwnd)
                    + " fg=" + Win32.className(Win32.foreground()) + " " + Win32.title(Win32.foreground()));
            ExplorerControl.clickItemsArea(hwnd);
            ExplorerControl.selectAll();
            ShellSelection shell = new ShellSelection();
            try {
                List<ShellSelection.SelectedItem> selected = shell.selectionFor(target.hwnd());
                System.out.println("selected=" + selected.size());
                selected.stream().limit(3).forEach(i -> System.out.println("  " + i.path()));
            } finally {
                shell.close();
            }
        } finally {
            ExplorerControl.focus(original);
        }
    }
}
