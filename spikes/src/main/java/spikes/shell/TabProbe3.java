package spikes.shell;

import com.sun.jna.platform.win32.COM.util.Factory;
import com.sun.jna.platform.win32.COM.util.IDispatch;
import spikes.win.ExplorerControl;
import spikes.win.Keys;
import spikes.win.KeysUnicode;
import spikes.win.Win32;

/** Looks for an in-process way to tell which tab is active. */
public final class TabProbe3 {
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
            System.out.println("== single tab, all selected; title='" + Win32.title(window) + "'");
            dump();

            Keys.chord(Keys.VK_CONTROL, 0x54);
            ExplorerControl.sleep(2500);
            Keys.chord(Keys.VK_CONTROL, 0x4C);
            ExplorerControl.sleep(300);
            for (char c : "C:\\dev\\spike-testdata\\mixed".toCharArray()) {
                KeysUnicode.type(c);
            }
            Keys.press(Keys.VK_RETURN);
            ExplorerControl.sleep(3000);
            System.out.println("== 2 tabs, active=new(mixed); title='" + Win32.title(window) + "'");
            dump();

            Keys.chord(Keys.VK_CONTROL, 0x09);
            ExplorerControl.sleep(1500);
            System.out.println("== switched to images; title='" + Win32.title(window) + "'");
            dump();

            Keys.chord(Keys.VK_CONTROL, 0x09);
            ExplorerControl.sleep(1200);
            System.out.println("== switched to mixed; title='" + Win32.title(window) + "'");
            dump();

            Keys.chord(Keys.VK_CONTROL, 0x57);
            ExplorerControl.sleep(1200);
            System.out.println("== after closing mixed tab; title='" + Win32.title(window) + "'");
            dump();
        } finally {
            ExplorerControl.focus(original);
        }
    }

    private static void dump() {
        Factory factory = new Factory();
        try {
            ShellSelection.IShellDispatch shell = factory.createObject(ShellSelection.IShellDispatch.class);
            IDispatch windows = shell.getWindows();
            int count = windows.getProperty(Number.class, "Count").intValue();
            for (int i = 0; i < count; i++) {
                IDispatch w = windows.invokeMethod(IDispatch.class, "Item", i);
                Object visible = safe(() -> w.getProperty(Boolean.class, "Visible"));
                Object loc = safe(() -> w.getProperty(String.class, "LocationURL"));
                IDispatch doc = safeDispatch(() -> w.getProperty(IDispatch.class, "Document"));
                Object focused = doc == null ? "no-doc" : safe(() -> {
                    IDispatch item = doc.getProperty(IDispatch.class, "FocusedItem");
                    return item == null ? "null" : item.getProperty(String.class, "Path");
                });
                Object folder = doc == null ? "no-doc" : safe(() -> {
                    IDispatch f = doc.getProperty(IDispatch.class, "Folder");
                    IDispatch self = f.getProperty(IDispatch.class, "Self");
                    return self.getProperty(String.class, "Path");
                });
                Object selected = doc == null ? "no-doc" : safe(() -> {
                    IDispatch items = doc.invokeMethod(IDispatch.class, "SelectedItems");
                    return items.getProperty(Number.class, "Count");
                });
                System.out.printf("  [%d] loc='%s' visible=%s selected=%s focused='%s' folder='%s'%n",
                        i, loc, visible, selected, focused, folder);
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

    private static IDispatch safeDispatch(Getter g) {
        try {
            return (IDispatch) g.get();
        } catch (Throwable t) {
            return null;
        }
    }
}
