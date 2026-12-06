package spikes.hotkey;

import com.sun.jna.platform.win32.Kernel32;
import com.sun.jna.platform.win32.User32;
import com.sun.jna.platform.win32.WinDef;
import com.sun.jna.platform.win32.WinDef.DWORD;
import com.sun.jna.platform.win32.WinDef.HWND;
import com.sun.jna.platform.win32.WinDef.LPARAM;
import com.sun.jna.platform.win32.WinDef.WPARAM;
import com.sun.jna.platform.win32.WinUser;
import com.sun.jna.platform.win32.WinUser.MSG;
import com.github.kwhat.jnativehook.GlobalScreen;
import com.github.kwhat.jnativehook.keyboard.NativeKeyEvent;
import com.github.kwhat.jnativehook.keyboard.NativeKeyListener;
import spikes.win.ExplorerControl;
import spikes.win.Keys;
import spikes.win.Win32;

import javax.swing.JFrame;
import javax.swing.JTextArea;
import java.awt.KeyEventDispatcher;
import java.awt.KeyboardFocusManager;
import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Compares RegisterHotKey (JNA, own message-loop thread) with JNativeHook.
 *
 * <p>Only the spike's own Ctrl+Alt+F9 / Ctrl+Alt+F10 combinations are synthesised, and only while
 * the spike's own window is foreground. No keystroke content is recorded.</p>
 */
public final class HotkeyProbe {
    static final int MOD_ALT = 1;
    static final int MOD_CONTROL = 2;
    static final int MOD_SHIFT = 4;
    static final int MOD_NOREPEAT = 0x4000;
    static final int WM_HOTKEY = 0x0312;
    static final int WM_QUIT = 0x0012;

    static final int VK_F9 = 0x78;
    static final int VK_F10 = 0x79;

    private static final String FRAME_TITLE = "hotkey spike - test window (do not type here)";
    private static volatile long frameHwnd;
    private static final AtomicInteger appF9 = new AtomicInteger();
    private static final AtomicInteger appF10 = new AtomicInteger();
    private static final AtomicInteger hookKeys = new AtomicInteger();
    private static final List<Long> hookLatencies = new ArrayList<>();
    private static volatile long lastChordSentAt;

    public static void main(String[] args) throws Exception {
        HWND original = Win32.foreground();
        JFrame frame = buildFrame();
        try {
            System.out.println("{\"env\":\"windows 11, 125% scale, foreground class before test="
                    + Win32.className(original) + "\"}");
            System.out.println("{\"step\":\"frame-focused\",\"ok\":" + focusFrame(frame) + "}");

            // Baseline: no global consumer, so the focused app sees the whole chord.
            int before = appF9.get();
            sendChord(Keys.VK_CONTROL, Keys.VK_MENU, VK_F9);
            pause(250);
            System.out.println("{\"test\":\"baseline-key-reaches-app\",\"f9Events\":" + (appF9.get() - before) + "}");

            RegisterHotKeyLoop hotkey = new RegisterHotKeyLoop(MOD_CONTROL | MOD_ALT | MOD_NOREPEAT, VK_F9);
            boolean registered = hotkey.start();
            System.out.println("{\"test\":\"register-hotkey\",\"ok\":" + registered
                    + ",\"error\":\"" + hotkey.startError() + "\"}");

            RegisterHotKeyLoop taken = new RegisterHotKeyLoop(MOD_CONTROL | MOD_ALT | MOD_NOREPEAT, VK_F9);
            boolean second = taken.start();
            System.out.println("{\"test\":\"taken-combination\",\"secondRegistrationSucceeded\":" + second
                    + ",\"error\":\"" + taken.startError() + "\"}");
            if (second) {
                taken.stop();
            }

            // No other app owns Ctrl+Alt+F9: the hotkey must consume it.
            before = appF9.get();
            List<Long> hotkeyLatencies = new ArrayList<>();
            for (int i = 0; i < 20; i++) {
                sendChord(Keys.VK_CONTROL, Keys.VK_MENU, VK_F9);
                Long latency = hotkey.next(1500);
                if (latency != null) {
                    hotkeyLatencies.add(latency);
                }
                pause(90);
            }
            pause(200);
            System.out.println("{\"test\":\"register-hotkey-latency\",\"samples\":" + hotkeyLatencies.size()
                    + ",\"medianMs\":" + median(hotkeyLatencies) + ",\"ms\":" + hotkeyLatencies
                    + ",\"appSawF9\":" + (appF9.get() - before) + "}");

            hotkey.stop();

            // JNativeHook observes without consuming, so the focused app still gets the key.
            startJNativeHook();
            before = appF10.get();
            int keysBefore = hookKeys.get();
            List<Long> jnhLatencies = new ArrayList<>();
            for (int i = 0; i < 20; i++) {
                long sentAt = System.currentTimeMillis();
                sendChord(Keys.VK_CONTROL, Keys.VK_MENU, VK_F10);
                pause(90);
                jnhLatencies.add(System.currentTimeMillis() - sentAt - 90);
            }
            pause(200);
            System.out.println("{\"test\":\"jnativehook\",\"keyEvents\":" + (hookKeys.get() - keysBefore)
                    + ",\"appSawF10\":" + (appF10.get() - before)
                    + ",\"medianMs\":" + median(hookLatencies)
                    + ",\"coarseSendToReadMs\":" + medianMillis(jnhLatencies) + "}");

            // Conflict: another app reserves the same combination, but the hook still reports it.
            RegisterHotKeyLoop conflict = new RegisterHotKeyLoop(MOD_CONTROL | MOD_ALT | MOD_NOREPEAT, VK_F10);
            boolean conflictRegistered = conflict.start();
            before = appF10.get();
            keysBefore = hookKeys.get();
            sendChord(Keys.VK_CONTROL, Keys.VK_MENU, VK_F10);
            pause(300);
            Long conflictLatency = conflict.next(1500);
            System.out.println("{\"test\":\"jnativehook-vs-reserved\",\"reservationOk\":" + conflictRegistered
                    + ",\"hotkeyFired\":" + (conflictLatency != null)
                    + ",\"hookStillFired\":" + (hookKeys.get() - keysBefore > 0)
                    + ",\"appSawF10\":" + (appF10.get() - before) + "}");
            conflict.stop();
        } finally {
            shutdownJNativeHook();
            frame.dispose();
            Keys.releaseModifiers();
            ExplorerControl.focus(original);
            System.out.println("{\"step\":\"restored-foreground\",\"class\":\"" + Win32.className(Win32.foreground()) + "\"}");
        }
    }

    private static JFrame buildFrame() {
        JFrame frame = new JFrame(FRAME_TITLE);
        JTextArea area = new JTextArea("spike test window");
        frame.add(area);
        frame.setSize(380, 140);
        frame.setLocation(80, 80);
        frame.setAlwaysOnTop(true);
        frame.setVisible(true);
        KeyboardFocusManager.getCurrentKeyboardFocusManager().addKeyEventDispatcher(new KeyEventDispatcher() {
            @Override
            public boolean dispatchKeyEvent(KeyEvent e) {
                if (e.getID() != KeyEvent.KEY_PRESSED) {
                    return false;
                }
                if (e.getKeyCode() == KeyEvent.VK_F9) {
                    appF9.incrementAndGet();
                } else if (e.getKeyCode() == KeyEvent.VK_F10) {
                    appF10.incrementAndGet();
                }
                return false;
            }
        });
        return frame;
    }

    private static boolean focusFrame(JFrame frame) {
        HWND hwnd = User32.INSTANCE.FindWindow(null, FRAME_TITLE);
        if (hwnd == null) {
            return false;
        }
        frameHwnd = Win32.handle(hwnd);
        for (int i = 0; i < 10; i++) {
            if (ExplorerControl.focus(hwnd)) {
                return true;
            }
            pause(150);
        }
        return false;
    }

    private static void sendChord(int modifier, int modifier2, int vk) {
        // Focus check before synthetic input: never type into whatever the user is doing.
        if (frameHwnd == 0 || Win32.handle(Win32.foreground()) != frameHwnd) {
            return;
        }
        lastChordSentAt = System.currentTimeMillis();
        Keys.key(modifier, false);
        Keys.key(modifier2, false);
        Keys.press(vk);
        Keys.key(modifier2, true);
        Keys.key(modifier, true);
    }

    private static void startJNativeHook() throws Exception {
        GlobalScreen.registerNativeHook();
        GlobalScreen.addNativeKeyListener(new NativeKeyListener() {
            @Override
            public void nativeKeyPressed(NativeKeyEvent e) {
                hookKeys.incrementAndGet();
                long sentAt = lastChordSentAt;
                if (sentAt != 0) {
                    hookLatencies.add(System.currentTimeMillis() - sentAt);
                }
            }
        });
        System.out.println("{\"test\":\"jnativehook-register\",\"ok\":true}");
    }

    private static void shutdownJNativeHook() {
        try {
            GlobalScreen.unregisterNativeHook();
        } catch (Throwable ignored) {
        }
    }

    private static void pause(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    static Double median(List<Long> values) {
        if (values.isEmpty()) {
            return null;
        }
        List<Long> sorted = new ArrayList<>(values);
        sorted.sort(Long::compare);
        int mid = sorted.size() / 2;
        double m = sorted.size() % 2 == 1 ? sorted.get(mid) : (sorted.get(mid - 1) + sorted.get(mid)) / 2.0;
        return Math.round(m * 100.0) / 100.0;
    }

    static Double medianMillis(List<Long> values) {
        return median(values);
    }

    /** One RegisterHotKey owner with its own message-loop thread. */
    static final class RegisterHotKeyLoop {
        private final int modifiers;
        private final int vk;
        private final BlockingQueue<Long> events = new ArrayBlockingQueue<>(256);
        private final CountDownLatch ready = new CountDownLatch(1);
        private volatile boolean ok;
        private volatile String error = "";
        private volatile int threadId;
        private Thread thread;

        RegisterHotKeyLoop(int modifiers, int vk) {
            this.modifiers = modifiers;
            this.vk = vk;
        }

        boolean start() throws InterruptedException {
            thread = new Thread(this::run, "spike-hotkey-loop");
            thread.setDaemon(true);
            thread.start();
            ready.await(3, TimeUnit.SECONDS);
            return ok;
        }

        String startError() {
            return error;
        }

        Long next(long timeoutMs) throws InterruptedException {
            return events.poll(timeoutMs, TimeUnit.MILLISECONDS);
        }

        void stop() {
            if (threadId != 0) {
                User32.INSTANCE.PostThreadMessage(threadId, WM_QUIT, new WPARAM(0), new LPARAM(0));
            }
            try {
                if (thread != null) {
                    thread.join(1000);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }

        private void run() {
            threadId = Kernel32.INSTANCE.GetCurrentThreadId();
            ok = User32.INSTANCE.RegisterHotKey(null, 1, modifiers, vk);
            if (!ok) {
                error = "RegisterHotKey failed, GetLastError=" + Kernel32.INSTANCE.GetLastError();
            }
            ready.countDown();
            if (!ok) {
                return;
            }
            try {
                MSG msg = new MSG();
                while (User32.INSTANCE.GetMessage(msg, null, 0, 0) > 0) {
                    if (msg.message == WM_HOTKEY) {
                        long now = Kernel32.INSTANCE.GetTickCount64();
                        events.offer(Math.max(0, now - (long) msg.time));
                    }
                }
            } finally {
                User32.INSTANCE.UnregisterHotKey(null, 1);
            }
        }
    }
}
