package spikes.shell;

import com.sun.jna.platform.win32.COM.util.Factory;
import com.sun.jna.platform.win32.COM.util.IDispatch;
import spikes.win.ExplorerControl;
import spikes.win.Keys;
import spikes.win.Win32;

/** Deeper tab probe: which ShellWindow item is the active tab? */
public final class TabProbe2 {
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
            ExplorerControl.clickItemsArea(window);
            ExplorerControl.selectAll();
            System.out.println("== single tab, all selected");
            dump();

            Keys.chord(Keys.VK_CONTROL, 0x54); // Ctrl+T
            ExplorerControl.sleep(2500);
            System.out.println("== 2 tabs, new tab active");
            dump();

            // Ctrl+L, type a path, Enter: navigate the active tab.
            Keys.chord(Keys.VK_CONTROL, 0x4C);
            ExplorerControl.sleep(300);
            typeText("C:\\dev\\spike-testdata\\mixed");
            ExplorerControl.sleep(200);
            Keys.press(Keys.VK_RETURN);
            ExplorerControl.sleep(3000);
            System.out.println("== after navigating active tab to mixed");
            dump();

            Keys.chord(Keys.VK_CONTROL, 0x09); // Ctrl+Tab -> previous tab
            ExplorerControl.sleep(1500);
            System.out.println("== after Ctrl+Tab (previous)");
            dump();

            Keys.chord(Keys.VK_CONTROL, 0x09); // back to new tab
            ExplorerControl.sleep(1500);
            System.out.println("== after Ctrl+Tab (next)");
            dump();

            Keys.chord(Keys.VK_CONTROL, 0x57); // Ctrl+W close active tab
            ExplorerControl.sleep(1500);
            System.out.println("== after Ctrl+W");
            dump();
        } finally {
            ExplorerControl.focus(original);
        }
    }

    private static void typeText(String text) {
        for (char c : text.toCharArray()) {
            spikes.win.KeysUnicode.type(c);
        }
    }

    private static void dump() {
        Factory factory = new Factory();
        try {
            ShellSelection.IShellDispatch shell = factory.createObject(ShellSelection.IShellDispatch.class);
            IDispatch windows = shell.getWindows();
            int count = windows.getProperty(Number.class, "Count").intValue();
            System.out.println("  collection count=" + count);
            for (int i = 0; i < count; i++) {
                IDispatch w = windows.invokeMethod(IDispatch.class, "Item", i);
                System.out.printf("  [%d] hwnd=%s loc='%s' visible=%s%n",
                        i,
                        safe(() -> w.getProperty(Number.class, "HWND")),
                        safe(() -> w.getProperty(String.class, "LocationURL")),
                        safe(() -> w.getProperty(Boolean.class, "Visible")));
            }
        } finally {
            factory.disposeAll();
        }
    }

    private interface Getter {
        Object get();
    }

    private static Object safe(Getter g) {
        try {
            return g.get();
        } catch (Throwable t) {
            return "ERR:" + t.getClass().getSimpleName();
        }
    }
}
