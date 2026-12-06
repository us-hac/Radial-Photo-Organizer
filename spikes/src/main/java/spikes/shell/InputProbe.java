package spikes.shell;

import spikes.win.ExplorerControl;
import spikes.win.ExplorerLauncher;
import spikes.win.Keys;
import spikes.win.Win32;

/** Isolates synthetic input problems: one action at a time, with foreground and modifier state. */
public final class InputProbe {
    public static void main(String[] args) {
        var original = Win32.foreground();
        Keys.releaseModifiers();
        ExplorerControl.sleep(300);
        ShellSelection.WindowInfo target = null;
        try {
            target = ExplorerLauncher.openSelect("C:\\dev\\spike-testdata\\images\\img-002.png");
            if (target == null) {
                System.out.println("openSelect failed");
                return;
            }
            var hwnd = Win32.hwnd(target.hwnd());
            ExplorerControl.sleep(1200);
            ExplorerControl.focus(hwnd);
            state("start");
            Keys.chord(Keys.VK_CONTROL, Keys.VK_A);
            ExplorerControl.sleep(700);
            state("after Ctrl+A");
            Keys.key(Keys.VK_SHIFT, false);
            ExplorerControl.sleep(100);
            state("after Shift down");
            Keys.press(Keys.VK_DOWN);
            ExplorerControl.sleep(200);
            state("after Down");
            Keys.key(Keys.VK_SHIFT, true);
            ExplorerControl.sleep(300);
            state("after Shift up");
        } finally {
            Keys.releaseModifiers();
            ExplorerControl.focus(original);
            if (target != null) {
                ExplorerLauncher.close(target.hwnd());
            }
        }
    }

    private static void state(String label) {
        var fg = Win32.foreground();
        int shift = Win32.U32.GetAsyncKeyState(Keys.VK_SHIFT) & 0x8000;
        int ctrl = Win32.U32.GetAsyncKeyState(Keys.VK_CONTROL) & 0x8000;
        int alt = Win32.U32.GetAsyncKeyState(Keys.VK_MENU) & 0x8000;
        int lwin = Win32.U32.GetAsyncKeyState(0x5B) & 0x8000;
        ShellSelection s = new ShellSelection();
        try {
            ShellSelection.SelectionResult r = s.selectionForActive(Win32.handle(fg));
            System.out.printf("%s: fg=%s '%s' shift=%d ctrl=%d alt=%d win=%d count=%d err=%s%n",
                    label, Win32.className(fg), Win32.title(fg), shift, ctrl, alt, lwin,
                    r.items().size(), r.error());
        } finally {
            s.close();
        }
    }
}
