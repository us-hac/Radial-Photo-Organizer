package spikes.shell;

import spikes.win.ExplorerControl;
import spikes.win.Keys;
import spikes.win.KeysUnicode;
import spikes.win.Win32;

public final class TabSelectionCheck {
    public static void main(String[] args) {
        var original = Win32.foreground();
        try {
            ShellSelection.WindowInfo target = ExplorerControl.findByPath("C:\\dev\\spike-testdata\\images");
            if (target == null) {
                System.out.println("images window not found");
                return;
            }
            var window = Win32.hwnd(target.hwnd());
            ExplorerControl.focus(window);
            Keys.chord(Keys.VK_CONTROL, 0x54);
            ExplorerControl.sleep(2000);
            Keys.chord(Keys.VK_CONTROL, 0x4C);
            ExplorerControl.sleep(300);
            for (char c : "C:\\dev\\spike-testdata\\mixed".toCharArray()) {
                KeysUnicode.type(c);
            }
            Keys.press(Keys.VK_RETURN);
            ExplorerControl.sleep(2500);
            ExplorerControl.focus(window);
            ExplorerControl.clickItemsArea(window);
            ExplorerControl.selectAll();
            dump("mixed active (expect 30)");
            Keys.chord(Keys.VK_CONTROL, 0x09);
            ExplorerControl.sleep(1200);
            ExplorerControl.focus(window);
            dump("images active (expect 315)");
            Keys.chord(Keys.VK_CONTROL, 0x57);
            ExplorerControl.sleep(1000);
        } finally {
            ExplorerControl.focus(original);
        }
    }

    private static void dump(String label) {
        ShellSelection shell = new ShellSelection();
        try {
            long fg = Win32.handle(Win32.foreground());
            ShellSelection.SelectionResult r = shell.selectionForActive(fg);
            System.out.println(label + ": activeTab='" + r.activeTab() + "' candidates=" + r.candidateTabs()
                    + " count=" + r.items().size() + " error=" + r.error());
            r.items().stream().limit(2).forEach(i -> System.out.println("    " + i.path()));
        } finally {
            shell.close();
        }
    }
}
