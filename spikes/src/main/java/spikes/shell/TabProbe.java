package spikes.shell;

import com.sun.jna.platform.win32.WinDef.HWND;
import spikes.win.ExplorerControl;
import spikes.win.Keys;
import spikes.win.Win32;

import java.util.List;

/** Checks how Shell.Application.Windows() represents Explorer tabs. Test window only. */
public final class TabProbe {
    public static void main(String[] args) {
        HWND original = Win32.foreground();
        HWND window = null;
        try {
            ShellSelection.WindowInfo target = ExplorerControl.findByPath("C:\\dev\\spike-testdata\\images");
            if (target == null) {
                System.out.println("images window not found");
                return;
            }
            window = Win32.hwnd(target.hwnd());
            ExplorerControl.focus(window);
            ExplorerControl.clickItemsArea(window);
            System.out.println("before tabs: " + describe());
            Keys.chord(Keys.VK_CONTROL, 0x54); // Ctrl+T
            ExplorerControl.sleep(2500);
            System.out.println("after Ctrl+T: " + describe());
            Keys.chord(Keys.VK_CONTROL, 0x57); // Ctrl+W
            ExplorerControl.sleep(1500);
            System.out.println("after Ctrl+W: " + describe());
        } finally {
            ExplorerControl.focus(original);
        }
    }

    private static String describe() {
        List<ShellSelection.WindowInfo> windows = ExplorerControl.windows();
        StringBuilder sb = new StringBuilder("count=" + windows.size());
        for (ShellSelection.WindowInfo w : windows) {
            sb.append("\n    hwnd=").append(w.hwnd()).append(" loc=").append(w.locationUrl())
                    .append(" selected=").append(w.selectedCount()).append(" err=").append(w.error());
        }
        int fg = (int) Win32.handle(Win32.foreground());
        sb.append("\n    fg=").append(fg).append(" class=").append(Win32.className(Win32.foreground()));
        return sb.toString();
    }
}
