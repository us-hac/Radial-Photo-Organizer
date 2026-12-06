package spikes.shell;

import com.sun.jna.Pointer;
import com.sun.jna.platform.win32.WinDef.HWND;
import com.sun.jna.platform.win32.WinUser;
import spikes.win.ExplorerControl;
import spikes.win.Keys;
import spikes.win.KeysUnicode;
import spikes.win.Win32;

/** Dumps child windows of an Explorer window with two tabs, looking for active-tab state. */
public final class ChildProbe {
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
            ExplorerControl.sleep(2200);
            Keys.chord(Keys.VK_CONTROL, 0x4C);
            ExplorerControl.sleep(300);
            for (char c : "C:\\dev\\spike-testdata\\mixed".toCharArray()) {
                KeysUnicode.type(c);
            }
            Keys.press(Keys.VK_RETURN);
            ExplorerControl.sleep(2500);
            System.out.println("title='" + Win32.title(window) + "'");
            Win32.U32.EnumChildWindows(window, (hwnd, data) -> {
                String cls = Win32.className(hwnd);
                String text = Win32.title(hwnd);
                boolean vis = Win32.U32.IsWindowVisible(hwnd);
                if (vis || cls.contains("Tab") || cls.contains("DirectUI") || cls.contains("Edit")
                        || cls.contains("Address") || cls.contains("Toolbar")) {
                    System.out.printf("  hwnd=%s vis=%s class='%s' text='%s'%n",
                            Win32.handle(hwnd), vis, cls, text);
                }
                return true;
            }, Pointer.NULL);
            Keys.chord(Keys.VK_CONTROL, 0x57);
            ExplorerControl.sleep(1200);
        } finally {
            ExplorerControl.focus(original);
        }
    }
}
