package spikes.shell;

import spikes.win.ExplorerControl;
import spikes.win.Keys;
import spikes.win.Win32;

public final class SelectionModes {
    public static void main(String[] args) {
        var original = Win32.foreground();
        try {
            var target = ExplorerControl.findByPath("C:\\dev\\spike-testdata\\images");
            if (target == null) {
                System.out.println("not found");
                return;
            }
            var hwnd = Win32.hwnd(target.hwnd());
            ExplorerControl.focus(hwnd);
            ExplorerControl.clickItemsArea(hwnd);
            count("after click");
            Keys.press(Keys.VK_ESCAPE);
            ExplorerControl.sleep(300);
            count("after Esc");
            Keys.press(Keys.VK_HOME);
            ExplorerControl.sleep(300);
            count("after Home");
            Keys.key(Keys.VK_SHIFT, false);
            for (int i = 0; i < 9; i++) {
                Keys.press(Keys.VK_DOWN);
                ExplorerControl.sleep(30);
            }
            Keys.key(Keys.VK_SHIFT, true);
            ExplorerControl.sleep(300);
            count("after Shift+Down x9");
            Keys.chord(Keys.VK_CONTROL, Keys.VK_A);
            ExplorerControl.sleep(300);
            count("after Ctrl+A");
            Keys.press(Keys.VK_ESCAPE);
            ExplorerControl.sleep(300);
            count("after Esc again");
        } finally {
            ExplorerControl.focus(original);
        }
    }

    private static void count(String label) {
        ShellSelection s = new ShellSelection();
        try {
            var fg = Win32.foreground();
            ShellSelection.SelectionResult r = s.selectionForActive(Win32.handle(fg));
            System.out.println(label + ": fg=" + Win32.className(fg) + " '" + Win32.title(fg)
                    + "' active='" + r.activeTab() + "' candidates=" + r.candidateTabs()
                    + " count=" + r.items().size() + " err=" + r.error());
        } finally {
            s.close();
        }
    }
}
