package spikes.win;

import com.sun.jna.platform.win32.Kernel32;
import com.sun.jna.platform.win32.WinDef;
import com.sun.jna.platform.win32.WinDef.DWORD;
import com.sun.jna.platform.win32.WinDef.HWND;
import spikes.shell.ShellSelection;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;

/** Test-only helpers to open/focus Explorer windows and set a selection. */
public final class ExplorerControl {
    private ExplorerControl() {
    }

    public static List<ShellSelection.WindowInfo> windows() {
        ShellSelection shell = new ShellSelection();
        try {
            return shell.windows();
        } finally {
            shell.close();
        }
    }

    public static ShellSelection.WindowInfo findByPath(String path) {
        String wanted = normalize(path);
        for (ShellSelection.WindowInfo w : windows()) {
            if (normalizeUrl(w.locationUrl()).equals(wanted)) {
                return w;
            }
        }
        return null;
    }

    public static String normalize(String path) {
        String p = path.replace('/', '\\');
        while (p.length() > 3 && p.endsWith("\\")) {
            p = p.substring(0, p.length() - 1);
        }
        return p.toLowerCase(Locale.ROOT);
    }

    public static String normalizeUrl(String url) {
        String u = url;
        if (u.startsWith("file:///")) {
            u = u.substring("file:///".length());
        }
        u = decodeUrl(u);
        return normalize(u);
    }

    /**
     * Explorer percent-encodes non-ASCII file URLs with the ANSI code page (for example %E9 for
     * e-acute), not always UTF-8. Try UTF-8 first and fall back to ISO-8859-1 if it produced
     * replacement characters, so both encodings round-trip.
     */
    public static String decodeUrl(String encoded) {
        String utf8 = URLDecoder.decode(encoded, StandardCharsets.UTF_8);
        if (utf8.indexOf('\uFFFD') >= 0) {
            try {
                return URLDecoder.decode(encoded, "windows-1252");
            } catch (Exception ignored) {
                return utf8;
            }
        }
        return utf8;
    }

    public static boolean focus(HWND hwnd) {
        if (hwnd == null) {
            return false;
        }
        if (Win32.handle(Win32.foreground()) == Win32.handle(hwnd)) {
            return true;
        }
        HWND fg = Win32.foreground();
        int self = Kernel32.INSTANCE.GetCurrentThreadId();
        int fgThread = Win32.threadOf(fg);
        int targetThread = Win32.threadOf(hwnd);
        boolean a1 = fgThread != 0 && Win32.U32.AttachThreadInput(new DWORD(self), new DWORD(fgThread), true);
        boolean a2 = targetThread != 0 && targetThread != fgThread
                && Win32.U32.AttachThreadInput(new DWORD(self), new DWORD(targetThread), true);
        try {
            Win32.U32.ShowWindow(hwnd, Win32.SW_RESTORE);
            Win32.U32.BringWindowToTop(hwnd);
            Win32.U32.SetForegroundWindow(hwnd);
            Win32.U32.SetFocus(hwnd);
        } finally {
            if (a2) {
                Win32.U32.AttachThreadInput(new DWORD(self), new DWORD(targetThread), false);
            }
            if (a1) {
                Win32.U32.AttachThreadInput(new DWORD(self), new DWORD(fgThread), false);
            }
        }
        sleep(120);
        return Win32.handle(Win32.foreground()) == Win32.handle(hwnd);
    }

    /** Clicks a point in the file list so keyboard selection commands target the items view. */
    public static void clickItemsArea(HWND hwnd) {
        WinDef.RECT r = new WinDef.RECT();
        Win32.U32.GetClientRect(hwnd, r);
        WinDef.POINT p = new WinDef.POINT();
        p.x = (r.left + r.right) * 62 / 100;
        p.y = (r.top + r.bottom) * 62 / 100;
        Win32.U32.ClientToScreen(hwnd, p);
        Keys.click(p.x, p.y, false);
        sleep(180);
    }

    /**
     * Clicks inside the file list only while the given window is foreground, so keyboard commands
     * such as Ctrl+A go to the items view. Returns false without clicking if focus changed.
     */
    public static boolean clickItemsAreaIfFocused(HWND hwnd) {
        if (hwnd == null || Win32.handle(Win32.foreground()) != Win32.handle(hwnd)) {
            return false;
        }
        WinDef.RECT r = new WinDef.RECT();
        Win32.U32.GetClientRect(hwnd, r);
        WinDef.POINT p = new WinDef.POINT();
        p.x = (r.left + r.right) * 62 / 100;
        p.y = (r.top + r.bottom) * 62 / 100;
        Win32.U32.ClientToScreen(hwnd, p);
        if (Win32.handle(Win32.foreground()) != Win32.handle(hwnd)) {
            return false;
        }
        Keys.click(p.x, p.y, false);
        sleep(160);
        return Win32.handle(Win32.foreground()) == Win32.handle(hwnd);
    }

    public static void selectAll() {
        Keys.chord(Keys.VK_CONTROL, Keys.VK_A);
        sleep(350);
    }

    /**
     * Select-all guarded by a foreground check. Used only on windows this harness opened.
     * Returns false without sending anything if another window became foreground.
     */
    public static boolean selectAllIfFocused(HWND expected) {
        if (expected == null || Win32.handle(Win32.foreground()) != Win32.handle(expected)) {
            return false;
        }
        Keys.chordAtomic(Keys.VK_CONTROL, Keys.VK_A);
        sleep(450);
        return Win32.handle(Win32.foreground()) == Win32.handle(expected);
    }

    /** Home then Shift+Down (n-1) times. Works in both icon and details views. */
    public static void selectFirst(int n) {
        Keys.press(Keys.VK_HOME);
        sleep(120);
        Keys.key(Keys.VK_SHIFT, false);
        for (int i = 1; i < n; i++) {
            Keys.press(Keys.VK_DOWN);
            sleep(25);
        }
        Keys.key(Keys.VK_SHIFT, true);
        sleep(300);
    }

    public static void close(HWND hwnd) {
        if (hwnd != null) {
            Win32.U32.PostMessage(hwnd, 0x0010, new WinDef.WPARAM(0), new WinDef.LPARAM(0));
        }
    }

    public static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
