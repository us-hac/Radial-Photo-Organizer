package spikes.shell;

import spikes.win.ExplorerControl;
import spikes.win.ExplorerLauncher;
import spikes.win.Keys;
import spikes.win.Win32;

/** Tests selection setup without clicking: /select, then Shift+Down and Ctrl+A. */
public final class SelectionModes2 {
    public static void main(String[] args) {
        var original = Win32.foreground();
        Keys.releaseModifiers();
        ShellSelection.WindowInfo target = null;
        try {
            target = ExplorerLauncher.openSelect("C:\\dev\\spike-testdata\\images\\img-001.png");
            if (target == null) {
                System.out.println("openSelect failed");
                return;
            }
            var hwnd = Win32.hwnd(target.hwnd());
            ExplorerControl.sleep(1200);
            System.out.println("focus=" + ExplorerControl.focus(hwnd));
            count("after /select");
            Keys.key(Keys.VK_SHIFT, false);
            for (int i = 0; i < 9; i++) {
                Keys.press(Keys.VK_DOWN);
                ExplorerControl.sleep(40);
            }
            Keys.key(Keys.VK_SHIFT, true);
            ExplorerControl.sleep(400);
            count("after Shift+Down x9");
            Keys.chord(Keys.VK_CONTROL, Keys.VK_A);
            ExplorerControl.sleep(500);
            count("after Ctrl+A");
        } finally {
            Keys.releaseModifiers();
            ExplorerControl.focus(original);
            if (target != null) {
                ExplorerLauncher.close(target.hwnd());
            }
        }
    }

    private static void count(String label) {
        ShellSelection s = new ShellSelection();
        try {
            var fg = Win32.foreground();
            ShellSelection.SelectionResult r = s.selectionForActive(Win32.handle(fg));
            System.out.println(label + ": fg=" + Win32.className(fg) + " '" + Win32.title(fg)
                    + "' active='" + r.activeTab() + "' count=" + r.items().size() + " err=" + r.error());
        } finally {
            s.close();
        }
    }
}
