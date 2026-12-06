package spikes.win;

import com.sun.jna.Native;
import com.sun.jna.platform.win32.User32;
import com.sun.jna.platform.win32.WinDef;
import com.sun.jna.platform.win32.WinDef.HWND;
import com.sun.jna.platform.win32.WinUser;
import com.sun.jna.ptr.IntByReference;
import com.sun.jna.win32.W32APIOptions;

/** Small Win32 surface shared by the spikes. Read-only: no input is logged. */
public final class Win32 {
    public interface U extends User32 {
        U INSTANCE = Native.load("user32", U.class, W32APIOptions.DEFAULT_OPTIONS);

        int GetDpiForWindow(HWND hwnd);

        boolean SetWindowPos(HWND hwnd, HWND insertAfter, int x, int y, int cx, int cy, int flags);

        boolean ShowWindow(HWND hwnd, int cmd);

        HWND WindowFromPoint(WinDef.POINT point);

        com.sun.jna.platform.win32.WinUser.HMONITOR MonitorFromPoint(WinDef.POINT point, int flags);

        boolean AllowSetForegroundWindow(int processId);

        boolean ClientToScreen(HWND hwnd, WinDef.POINT point);

        boolean BringWindowToTop(HWND hwnd);

        HWND SetFocus(HWND hwnd);

        short GetAsyncKeyState(int vKey);
    }

    public static final U U32 = U.INSTANCE;

    public static final int HWND_TOPMOST = -1;
    public static final int HWND_NOTOPMOST = -2;
    public static final int SWP_NOSIZE = 0x0001;
    public static final int SWP_NOMOVE = 0x0002;
    public static final int SWP_NOACTIVATE = 0x0010;
    public static final int SWP_SHOWWINDOW = 0x0040;
    public static final int SW_RESTORE = 9;
    public static final int MONITOR_DEFAULTTONEAREST = 2;
    public static final int ASFW_ANY = -1;

    private Win32() {
    }

    public static HWND foreground() {
        return U32.GetForegroundWindow();
    }

    public static int pidOf(HWND hwnd) {
        IntByReference pid = new IntByReference();
        U32.GetWindowThreadProcessId(hwnd, pid);
        return pid.getValue();
    }

    public static int threadOf(HWND hwnd) {
        return U32.GetWindowThreadProcessId(hwnd, null);
    }

    public static String className(HWND hwnd) {
        char[] buf = new char[256];
        int n = U32.GetClassName(hwnd, buf, buf.length);
        return new String(buf, 0, Math.max(n, 0));
    }

    public static String title(HWND hwnd) {
        char[] buf = new char[512];
        int n = U32.GetWindowText(hwnd, buf, buf.length);
        return new String(buf, 0, Math.max(n, 0));
    }

    public static long handle(HWND hwnd) {
        return hwnd == null ? 0 : com.sun.jna.Pointer.nativeValue(hwnd.getPointer());
    }

    public static HWND hwnd(long value) {
        return value == 0 ? null : new HWND(new com.sun.jna.Pointer(value));
    }

    public static boolean isExplorerWindow(HWND hwnd) {
        String cls = className(hwnd);
        return "CabinetWClass".equals(cls) || "ExploreWClass".equals(cls);
    }

    public static boolean isDesktop(HWND hwnd) {
        String cls = className(hwnd);
        return "Progman".equals(cls) || "WorkerW".equals(cls);
    }

    public static int dpiOf(HWND hwnd) {
        try {
            return U32.GetDpiForWindow(hwnd);
        } catch (Throwable t) {
            return 96;
        }
    }

    public static WinUser.HMONITOR monitorOf(HWND hwnd) {
        WinDef.RECT r = new WinDef.RECT();
        U32.GetWindowRect(hwnd, r);
        WinDef.POINT p = new WinDef.POINT((r.left + r.right) / 2, (r.top + r.bottom) / 2);
        return U32.MonitorFromPoint(p, MONITOR_DEFAULTTONEAREST);
    }

    public static void setTopmost(HWND hwnd, boolean topmost) {
        U32.SetWindowPos(hwnd, hwnd(topmost ? HWND_TOPMOST : HWND_NOTOPMOST), 0, 0, 0, 0,
                SWP_NOMOVE | SWP_NOSIZE | SWP_NOACTIVATE);
    }
}
