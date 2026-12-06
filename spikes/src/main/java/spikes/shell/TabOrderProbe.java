package spikes.shell;

import com.sun.jna.Pointer;
import spikes.win.ExplorerControl;
import spikes.win.Keys;
import spikes.win.KeysUnicode;
import spikes.win.Win32;

import java.util.ArrayList;
import java.util.List;

/** Checks whether the first ShellTabWindowClass in enum order follows the active tab. */
public final class TabOrderProbe {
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
            printTabs(window, "new tab active");
            Keys.chord(Keys.VK_CONTROL, 0x09);
            ExplorerControl.sleep(1200);
            printTabs(window, "previous tab active");
            Keys.chord(Keys.VK_CONTROL, 0x09);
            ExplorerControl.sleep(1200);
            printTabs(window, "next tab active");
            Keys.chord(Keys.VK_CONTROL, 0x57);
            ExplorerControl.sleep(1200);
            printTabs(window, "closed");
        } finally {
            ExplorerControl.focus(original);
        }
    }

    private static void printTabs(com.sun.jna.platform.win32.WinDef.HWND window, String label) {
        List<String> tabs = new ArrayList<>();
        Win32.U32.EnumChildWindows(window, (hwnd, data) -> {
            if ("ShellTabWindowClass".equals(Win32.className(hwnd))) {
                tabs.add(Win32.title(hwnd));
            }
            return true;
        }, Pointer.NULL);
        System.out.println(label + ": title='" + Win32.title(window) + "' tabWindows=" + tabs);
    }
}
