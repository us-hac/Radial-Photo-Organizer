package spikes.hotkey;

import com.sun.jna.platform.win32.Kernel32;
import com.sun.jna.platform.win32.User32;
import com.sun.jna.platform.win32.WinDef;
import com.sun.jna.platform.win32.WinDef.HWND;
import com.sun.jna.platform.win32.WinDef.LPARAM;
import com.sun.jna.platform.win32.WinDef.LRESULT;
import com.sun.jna.platform.win32.WinDef.POINT;
import com.sun.jna.platform.win32.WinDef.WPARAM;
import com.sun.jna.platform.win32.WinUser;
import com.sun.jna.platform.win32.WinUser.HHOOK;
import com.sun.jna.platform.win32.WinUser.MSG;
import spikes.win.ExplorerControl;
import spikes.win.Keys;
import spikes.win.Win32;

import javax.swing.JFrame;
import javax.swing.JTextArea;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Feasibility check for "modifier + middle click" global activation.
 *
 * <p>Installs a WH_MOUSE_LL hook on its own thread, moves the pointer over its own test window,
 * sends a middle click, and uninstalls the hook. It only ever clicks inside its own window.</p>
 */
public final class MouseHookProbe {
    private static final int WH_MOUSE_LL = 14;
    private static final int WM_MBUTTONDOWN = 0x0207;
    private static final int WM_MBUTTONUP = 0x0208;
    private static final int WM_QUIT = 0x0012;
    private static final int VK_CONTROL = 0x11;

    private static final AtomicInteger hookDowns = new AtomicInteger();
    private static final AtomicInteger hookUps = new AtomicInteger();
    private static final AtomicInteger ctrlDownAtHook = new AtomicInteger();
    private static final AtomicInteger frameMiddleClicks = new AtomicInteger();

    private static volatile boolean blockMiddle;
    private static volatile HHOOK hook;
    private static volatile int hookThreadId;

    public static void main(String[] args) throws Exception {
        HWND original = Win32.foreground();
        POINT originalCursor = new POINT();
        User32.INSTANCE.GetCursorPos(originalCursor);
        JFrame frame = new JFrame("mouse spike - test window");
        JTextArea area = new JTextArea("middle-click spike window");
        frame.add(area);
        frame.setSize(380, 140);
        frame.setLocation(80, 300);
        MouseAdapter middleCounter = new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getButton() == MouseEvent.BUTTON2) {
                    frameMiddleClicks.incrementAndGet();
                }
            }
        };
        frame.addMouseListener(middleCounter);
        area.addMouseListener(middleCounter);
        frame.setVisible(true);
        HWND frameHwnd = User32.INSTANCE.FindWindow(null, "mouse spike - test window");
        try {
            boolean focused = frameHwnd != null && ExplorerControl.focus(frameHwnd);
            System.out.println("{\"test\":\"mouse-frame-focused\",\"ok\":" + focused + "}");
            if (!focused) {
                return;
            }
            POINT centre = new POINT();
            WinDef.RECT r = new WinDef.RECT();
            User32.INSTANCE.GetWindowRect(frameHwnd, r);
            centre.x = (r.left + r.right) / 2;
            centre.y = (r.top + r.bottom) / 2;

            System.out.println("{\"test\":\"mouse-hook-install\",\"ok\":" + startHook() + "}");
            User32.INSTANCE.SetCursorPos(centre.x, centre.y);
            Thread.sleep(150);

            // Observational pass: hook sees modifier+middle click, app still gets the click.
            Keys.key(VK_CONTROL, false);
            try {
                Keys.middleClick();
                Thread.sleep(300);
            } finally {
                Keys.key(VK_CONTROL, true);
            }
            System.out.println("{\"test\":\"modifier-middle-click\",\"hookDowns\":" + hookDowns.get()
                    + ",\"hookUps\":" + hookUps.get()
                    + ",\"ctrlSeen\":" + (ctrlDownAtHook.get() > 0)
                    + ",\"frameClicks\":" + frameMiddleClicks.get() + "}");

            // Consuming pass: returning 1 from the hook stops delivery to the foreground app.
            blockMiddle = true;
            int appBefore = frameMiddleClicks.get();
            Keys.key(VK_CONTROL, false);
            try {
                Keys.middleClick();
                Thread.sleep(300);
            } finally {
                Keys.key(VK_CONTROL, true);
            }
            blockMiddle = false;
            System.out.println("{\"test\":\"hook-consume-middle\",\"frameClicksDelta\":"
                    + (frameMiddleClicks.get() - appBefore)
                    + ",\"hookDowns\":" + hookDowns.get() + "}");
        } finally {
            stopHook();
            User32.INSTANCE.SetCursorPos(originalCursor.x, originalCursor.y);
            frame.dispose();
            Keys.releaseModifiers();
            ExplorerControl.focus(original);
            System.out.println("{\"step\":\"restored\",\"foregroundClass\":\"" + Win32.className(Win32.foreground()) + "\"}");
        }
    }

    interface HookProc extends WinUser.HOOKPROC {
        LRESULT callback(int nCode, WPARAM wParam, LPARAM lParam);
    }

    private static final HookProc PROC = (nCode, wParam, lParam) -> {
        if (nCode >= 0) {
            int code = wParam.intValue();
            if (code == WM_MBUTTONDOWN) {
                hookDowns.incrementAndGet();
                if ((User32.INSTANCE.GetAsyncKeyState(VK_CONTROL) & 0x8000) != 0) {
                    ctrlDownAtHook.incrementAndGet();
                }
                if (blockMiddle) {
                    return new LRESULT(1);
                }
            } else if (code == WM_MBUTTONUP) {
                hookUps.incrementAndGet();
                if (blockMiddle) {
                    return new LRESULT(1);
                }
            }
        }
        return User32.INSTANCE.CallNextHookEx(hook, nCode, wParam, lParam);
    };

    private static boolean startHook() throws InterruptedException {
        CountDownLatch ready = new CountDownLatch(1);
        Thread t = new Thread(() -> {
            hookThreadId = Kernel32.INSTANCE.GetCurrentThreadId();
            hook = User32.INSTANCE.SetWindowsHookEx(WH_MOUSE_LL, PROC, null, 0);
            ready.countDown();
            if (hook == null) {
                return;
            }
            MSG msg = new MSG();
            while (User32.INSTANCE.GetMessage(msg, null, 0, 0) > 0) {
                // WH_MOUSE_LL callbacks are delivered while this thread pumps messages.
            }
            User32.INSTANCE.UnhookWindowsHookEx(hook);
            hook = null;
        }, "spike-mouse-hook");
        t.setDaemon(true);
        t.start();
        ready.await(3, TimeUnit.SECONDS);
        return hook != null;
    }

    private static void stopHook() {
        if (hookThreadId != 0) {
            User32.INSTANCE.PostThreadMessage(hookThreadId, WM_QUIT, new WPARAM(0), new LPARAM(0));
        }
        try {
            Thread.sleep(200);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
