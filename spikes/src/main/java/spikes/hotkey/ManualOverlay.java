package spikes.hotkey;

import com.radialorganizer.radial.RadialGeometry;
import com.radialorganizer.radial.RadialMenuController;
import com.radialorganizer.radial.RadialSlot;
import com.sun.jna.Pointer;
import com.sun.jna.platform.win32.Kernel32;
import com.sun.jna.platform.win32.User32;
import com.sun.jna.platform.win32.WinDef;
import com.sun.jna.platform.win32.WinDef.HWND;
import com.sun.jna.platform.win32.WinDef.LPARAM;
import com.sun.jna.platform.win32.WinDef.LRESULT;
import com.sun.jna.platform.win32.WinDef.POINT;
import com.sun.jna.platform.win32.WinDef.WPARAM;
import com.sun.jna.platform.win32.WinUser.HHOOK;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.event.Event;
import javafx.geometry.Rectangle2D;
import javafx.scene.Scene;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.stage.Screen;
import javafx.stage.Stage;
import javafx.stage.StageStyle;
import spikes.shell.Json;
import spikes.shell.ShellSelection;
import spikes.win.ExplorerControl;
import spikes.win.Win32;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Manual real-key version of the overlay probe. It waits for a real Ctrl+Alt+F9, opens the real
 * radial menu at the real pointer, and records what happened after the user finishes with real
 * keys. It never synthesises a key or a click.
 *
 * <p>Modes: {@code direct} and {@code attach} take focus; {@code hook} keeps Explorer foreground
 * and consumes only W/A/S/D, arrows, Enter and Esc through a WH_KEYBOARD_LL hook while the menu is
 * open. One JSON line per trial is appended to the results file.</p>
 */
public final class ManualOverlay extends Application {
    private static final String TITLE = "radial-manual-overlay";
    private static final int WH_KEYBOARD_LL = 13;
    private static final int WM_KEYDOWN = 0x0100;
    private static final int WM_KEYUP = 0x0101;
    private static final int WM_SYSKEYDOWN = 0x0104;
    private static final int WM_SYSKEYUP = 0x0105;
    private static final int VK_F9 = 0x78;
    private static final Set<Integer> CONSUMED = Set.of(
            0x57, 0x41, 0x53, 0x44, // W A S D
            0x25, 0x26, 0x27, 0x28, // arrows
            0x0D, 0x1B);            // Enter, Esc

    private Stage stage;
    private StackPane root;
    private RadialMenuController controller;
    private volatile HWND overlayHwnd;
    private volatile HHOOK hook;
    private volatile boolean menuOpen;

    private String mode;
    private int trials;
    private String tag;
    private Path out;

    @Override
    public void start(Stage ignored) {
        Config config = Config.parse(getParameters().getRaw());
        mode = config.mode();
        trials = config.trials();
        tag = config.tag();
        out = Path.of(config.out());

        Platform.setImplicitExit(false);
        stage = new Stage(StageStyle.TRANSPARENT);
        stage.setTitle(TITLE);
        stage.setAlwaysOnTop(true);
        stage.setResizable(false);
        root = new StackPane();
        root.setStyle("-fx-background-color: transparent;");
        Rectangle2D bounds = Screen.getPrimary().getVisualBounds();
        Scene scene = new Scene(root, bounds.getWidth(), bounds.getHeight(), Color.TRANSPARENT);
        stage.setScene(scene);
        stage.setX(bounds.getMinX());
        stage.setY(bounds.getMinY());
        controller = new RadialMenuController();
        controller.setOverlay(root);

        Thread worker = new Thread(this::run, "manual-overlay");
        worker.setDaemon(true);
        worker.start();
    }

    private void run() {
        System.err.println("Manual overlay probe");
        System.err.println("  mode=" + mode + "  trials=" + trials + "  tag=" + tag);
        System.err.println("  results: " + out.toAbsolutePath());
        System.err.println("Make the target Explorer window active, select the files, then press");
        System.err.println("Ctrl+Alt+F9. Use W/A/S/D or arrows, Enter to choose, Esc to cancel.");
        System.err.println("Each finished menu writes one line. The probe exits after " + trials + " trial(s).");

        if ("hook".equals(mode)) {
            installHook();
            if (hook == null) {
                System.err.println("ERROR: could not install the keyboard hook; stopping.");
                shutdown();
                return;
            }
        }

        HotkeyProbe.RegisterHotKeyLoop hotkey = new HotkeyProbe.RegisterHotKeyLoop(
                HotkeyProbe.MOD_CONTROL | HotkeyProbe.MOD_ALT | HotkeyProbe.MOD_NOREPEAT, VK_F9);
        boolean registered;
        try {
            registered = hotkey.start();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            registered = false;
        }
        if (!registered) {
            System.err.println("ERROR: RegisterHotKey failed: " + hotkey.startError());
            System.err.println("Close the app that owns Ctrl+Alt+F9 and run this probe again.");
            shutdown();
            return;
        }

        int done = 0;
        try {
            while (done < trials) {
                Long latency;
                try {
                    latency = hotkey.next(600_000);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
                if (latency == null) {
                    System.err.println("No hotkey within 10 minutes; stopping.");
                    break;
                }
                HWND explorer = Win32.foreground();
                if (explorer == null || !Win32.isExplorerWindow(explorer)) {
                    System.err.println("Hotkey fired, but the foreground window was not Explorer ("
                            + (explorer == null ? "null" : Win32.className(explorer) + " '"
                            + Win32.title(explorer) + "'") + "). Ignored; click Explorer and retry.");
                    continue;
                }
                try {
                    runTrial(explorer, latency);
                } catch (Throwable t) {
                    System.err.println("Trial error: " + t);
                    t.printStackTrace();
                }
                done++;
            }
        } finally {
            hotkey.stop();
            shutdown();
        }
    }

    private void runTrial(HWND explorer, long hotkeyLatencyMs) throws Exception {
        long explorerHwnd = Win32.handle(explorer);
        String explorerClass = Win32.className(explorer);
        String explorerTitle = Win32.title(explorer);
        Snapshot before = readSelection(explorerHwnd);

        Rectangle2D bounds = Screen.getPrimary().getVisualBounds();
        double scale = Screen.getPrimary().getOutputScaleX();
        POINT pointer = new POINT();
        User32.INSTANCE.GetCursorPos(pointer);
        double localX = pointer.x / scale - bounds.getMinX();
        double localY = pointer.y / scale - bounds.getMinY();
        RadialGeometry.Center center = RadialGeometry.clampCenter(
                localX, localY, bounds.getWidth(), bounds.getHeight());

        boolean hookMode = "hook".equals(mode);
        boolean attach = "attach".equals(mode);

        if (!showOverlay(hookMode)) {
            log(explorerHwnd, explorerClass, explorerTitle, hotkeyLatencyMs, before,
                    null, false, false, new Snapshot(-1, "", null, ""),
                    false, false, false, false,
                    pointer, scale, bounds, center, "overlay did not show");
            hideOverlay();
            return;
        }

        boolean focused = false;
        if (attach) {
            onFx(this::attachForeground, 2000);
        }
        if (!hookMode) {
            focused = waitForOverlayFocus(2500);
            if (!focused) {
                log(explorerHwnd, explorerClass, explorerTitle, hotkeyLatencyMs, before,
                        null, false, false, new Snapshot(-1, "", null, ""),
                        false, false, false, false,
                        pointer, scale, bounds, center, "overlay did not take focus");
                hideOverlay();
                return;
            }
        } else {
            sleep(150);
            boolean explorerFocused = ExplorerControl.focus(explorer);
            sleep(200);
            boolean explorerIsForeground = Win32.foreground() != null
                    && Win32.handle(Win32.foreground()) == explorerHwnd;
            if (!explorerFocused || !explorerIsForeground) {
                log(explorerHwnd, explorerClass, explorerTitle, hotkeyLatencyMs, before,
                        null, false, false, new Snapshot(-1, "", null, ""),
                        false, false, false, false,
                        pointer, scale, bounds, center, "could not keep Explorer foreground");
                hideOverlay();
                return;
            }
        }

        CountDownLatch closed = new CountDownLatch(1);
        AtomicReference<Integer> chosen = new AtomicReference<>();
        AtomicBoolean cancelled = new AtomicBoolean(false);
        AtomicBoolean menuShown = new AtomicBoolean(false);
        CountDownLatch opened = new CountDownLatch(1);

        if (hookMode) {
            menuOpen = true;
        }
        Platform.runLater(() -> {
            boolean ok = controller.open(localX, localY,
                    List.of(RadialSlot.of(0, "Album A"), RadialSlot.of(1, "Album B"),
                            RadialSlot.of(2, "Album C"), RadialSlot.of(3, "Album D")),
                    Math.max(before.count(), 0), false,
                    slot -> {
                        chosen.set(slot.position());
                        stage.hide();
                        closed.countDown();
                    },
                    () -> {
                        cancelled.set(true);
                        stage.hide();
                        closed.countDown();
                    });
            menuShown.set(ok);
            if (!ok) {
                closed.countDown();
            }
            opened.countDown();
        });
        opened.await(3, TimeUnit.SECONDS);

        boolean finished = closed.await(120, TimeUnit.SECONDS);
        menuOpen = false;
        if (!finished) {
            cancelled.set(true);
            System.err.println("Menu stayed open for 120 s; closing this trial.");
            hideOverlay();
        }
        sleep(250);

        boolean focusNatural = Win32.foreground() != null
                && Win32.handle(Win32.foreground()) == explorerHwnd;
        Snapshot after = readSelection(explorerHwnd);
        ExplorerControl.focus(explorer);
        boolean focusRestored = Win32.foreground() != null
                && Win32.handle(Win32.foreground()) == explorerHwnd;

        boolean selectionKept = before.count() == after.count()
                && before.error() == null && after.error() == null
                && Objects.equals(before.first(), after.first());

        String error = null;
        if (!menuShown.get()) {
            error = "controller.open returned false";
        } else if (!finished) {
            error = "menu close timeout";
        } else if (before.error() != null) {
            error = "selection before: " + before.error();
        } else if (after.error() != null) {
            error = "selection after: " + after.error();
        }

        log(explorerHwnd, explorerClass, explorerTitle, hotkeyLatencyMs, before,
                chosen.get(), cancelled.get(), menuShown.get(), after,
                focused, focusNatural, focusRestored, selectionKept,
                pointer, scale, bounds, center, error);

        hideOverlay();
    }

    private boolean showOverlay(boolean hookMode) {
        CountDownLatch done = new CountDownLatch(1);
        Platform.runLater(() -> {
            try {
                Rectangle2D bounds = Screen.getPrimary().getVisualBounds();
                stage.setX(bounds.getMinX());
                stage.setY(bounds.getMinY());
                stage.show();
                stage.toFront();
                if (!hookMode) {
                    stage.requestFocus();
                }
                overlayHwnd = User32.INSTANCE.FindWindow(null, TITLE);
            } finally {
                done.countDown();
            }
        });
        try {
            return done.await(3, TimeUnit.SECONDS) && overlayHwnd != null;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private void hideOverlay() {
        CountDownLatch done = new CountDownLatch(1);
        Platform.runLater(() -> {
            stage.hide();
            done.countDown();
        });
        try {
            done.await(2, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private boolean waitForOverlayFocus(long timeoutMs) {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            if (stage.isFocused() && overlayHwnd != null
                    && Win32.foreground() != null
                    && Win32.handle(Win32.foreground()) == Win32.handle(overlayHwnd)) {
                return true;
            }
            sleep(20);
        }
        return false;
    }

    private void attachForeground() {
        HWND target = User32.INSTANCE.FindWindow(null, TITLE);
        HWND foreground = Win32.foreground();
        if (target == null) {
            return;
        }
        int self = Kernel32.INSTANCE.GetCurrentThreadId();
        int fgThread = Win32.threadOf(foreground);
        int targetThread = Win32.threadOf(target);
        boolean a1 = fgThread != 0 && User32.INSTANCE.AttachThreadInput(
                new WinDef.DWORD(self), new WinDef.DWORD(fgThread), true);
        boolean a2 = targetThread != 0 && targetThread != fgThread && User32.INSTANCE.AttachThreadInput(
                new WinDef.DWORD(self), new WinDef.DWORD(targetThread), true);
        try {
            User32.INSTANCE.BringWindowToTop(target);
            User32.INSTANCE.SetForegroundWindow(target);
            User32.INSTANCE.SetFocus(target);
            stage.requestFocus();
        } finally {
            if (a2) {
                User32.INSTANCE.AttachThreadInput(
                        new WinDef.DWORD(self), new WinDef.DWORD(targetThread), false);
            }
            if (a1) {
                User32.INSTANCE.AttachThreadInput(
                        new WinDef.DWORD(self), new WinDef.DWORD(fgThread), false);
            }
        }
    }

    private void installHook() {
        CountDownLatch done = new CountDownLatch(1);
        Platform.runLater(() -> {
            try {
                hook = User32.INSTANCE.SetWindowsHookEx(WH_KEYBOARD_LL,
                        (HookProc) (nCode, wParam, lParam) -> {
                            if (nCode >= 0 && menuOpen) {
                                int message = wParam.intValue();
                                if (message == WM_KEYDOWN || message == WM_SYSKEYDOWN
                                        || message == WM_KEYUP || message == WM_SYSKEYUP) {
                                    int vk = new Pointer(lParam.longValue()).getInt(0);
                                    if (CONSUMED.contains(vk)) {
                                        if (message == WM_KEYDOWN || message == WM_SYSKEYDOWN) {
                                            Platform.runLater(() -> fireKey(vk));
                                        }
                                        return new LRESULT(1);
                                    }
                                }
                            }
                            return User32.INSTANCE.CallNextHookEx(hook, nCode, wParam, lParam);
                        }, null, 0);
            } finally {
                done.countDown();
            }
        });
        try {
            done.await(3, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private void fireKey(int vk) {
        if (!menuOpen || stage.getScene() == null) {
            return;
        }
        KeyCode code = switch (vk) {
            case 0x57 -> KeyCode.W;
            case 0x41 -> KeyCode.A;
            case 0x53 -> KeyCode.S;
            case 0x44 -> KeyCode.D;
            case 0x26 -> KeyCode.UP;
            case 0x28 -> KeyCode.DOWN;
            case 0x25 -> KeyCode.LEFT;
            case 0x27 -> KeyCode.RIGHT;
            case 0x0D -> KeyCode.ENTER;
            case 0x1B -> KeyCode.ESCAPE;
            default -> null;
        };
        if (code != null) {
            Event.fireEvent(stage.getScene(), new KeyEvent(KeyEvent.KEY_PRESSED, "", "", code,
                    false, false, false, false));
        }
    }

    private Snapshot readSelection(long hwnd) {
        try (ShellSelection shell = new ShellSelection()) {
            ShellSelection.SelectionResult result = shell.selectionForActive(hwnd, false);
            String first = result.items().isEmpty() ? "" : result.items().get(0).path();
            return new Snapshot(result.items().size(), first, result.error(), result.activeTab());
        } catch (Throwable t) {
            return new Snapshot(-1, "", String.valueOf(t), "");
        }
    }

    private void log(long explorerHwnd, String explorerClass, String explorerTitle,
                     long hotkeyLatencyMs, Snapshot before, Integer chosen, boolean cancelled,
                     boolean menuShown, Snapshot after, boolean focused, boolean focusNatural,
                     boolean focusRestored, boolean selectionKept, POINT pointer, double scale,
                     Rectangle2D bounds, RadialGeometry.Center center, String error) {
        StringBuilder json = new StringBuilder(1024);
        json.append("{\"test\":\"manual-overlay\",\"timestamp\":")
                .append(Json.str(Instant.now().toString()))
                .append(",\"tag\":").append(Json.str(tag))
                .append(",\"mode\":").append(Json.str(mode))
                .append(",\"hotkeyLatencyMs\":").append(hotkeyLatencyMs)
                .append(",\"explorerHwnd\":").append(explorerHwnd)
                .append(",\"explorerClass\":").append(Json.str(explorerClass))
                .append(",\"explorerTitle\":").append(Json.str(explorerTitle))
                .append(",\"activeTab\":").append(Json.str(before.activeTab()))
                .append(",\"selectionBefore\":").append(before.count())
                .append(",\"selectionAfter\":").append(after.count())
                .append(",\"selectionKept\":").append(selectionKept)
                .append(",\"chosen\":").append(chosen == null ? "null" : chosen)
                .append(",\"cancelled\":").append(cancelled)
                .append(",\"menuShown\":").append(menuShown)
                .append(",\"focused\":").append(focused)
                .append(",\"focusNatural\":").append(focusNatural)
                .append(",\"focusRestored\":").append(focusRestored)
                .append(",\"pointerPhysical\":[").append(pointer.x).append(',').append(pointer.y).append(']')
                .append(",\"pointerLogical\":[").append(round(pointer.x / scale)).append(',')
                .append(round(pointer.y / scale)).append(']')
                .append(",\"screenScale\":").append(scale)
                .append(",\"screenLogical\":\"").append(bounds.getWidth()).append('x')
                .append(bounds.getHeight()).append('"')
                .append(",\"menuCentre\":[").append(round(center.x())).append(',')
                .append(round(center.y())).append(']')
                .append(",\"error\":").append(Json.str(error))
                .append('}');

        String line = json.toString();
        try {
            Path parent = out.toAbsolutePath().getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Files.writeString(out, line + System.lineSeparator(), StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            System.err.println("  saved: " + line);
        } catch (IOException e) {
            System.err.println("Could not write " + out + ": " + e);
            System.out.println(line);
        }
    }

    private void shutdown() {
        if (hook != null) {
            CountDownLatch done = new CountDownLatch(1);
            Platform.runLater(() -> {
                try {
                    User32.INSTANCE.UnhookWindowsHookEx(hook);
                    hook = null;
                } finally {
                    done.countDown();
                }
            });
            try {
                done.await(2, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        CountDownLatch done = new CountDownLatch(1);
        Platform.runLater(() -> {
            stage.hide();
            Platform.exit();
            done.countDown();
        });
        try {
            done.await(2, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private boolean onFx(Runnable action, long timeoutMs) {
        CountDownLatch done = new CountDownLatch(1);
        Platform.runLater(() -> {
            try {
                action.run();
            } finally {
                done.countDown();
            }
        });
        try {
            return done.await(timeoutMs, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private static double round(double value) {
        return Math.round(value * 100.0) / 100.0;
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private interface HookProc extends com.sun.jna.platform.win32.WinUser.HOOKPROC {
        LRESULT callback(int nCode, WPARAM wParam, LPARAM lParam);
    }

    private record Snapshot(int count, String first, String error, String activeTab) {
    }

    private record Config(String mode, int trials, String tag, String out) {
        static Config parse(List<String> args) {
            String mode = "direct";
            int trials = 20;
            String tag = "";
            String out = "spikes/results/manual-overlay.jsonl";
            for (String arg : args) {
                if (arg.startsWith("--mode=")) {
                    mode = arg.substring("--mode=".length());
                } else if (arg.startsWith("--trials=")) {
                    trials = Math.max(1, Math.min(100, Integer.parseInt(arg.substring("--trials=".length()))));
                } else if (arg.startsWith("--tag=")) {
                    tag = arg.substring("--tag=".length());
                } else if (arg.startsWith("--out=")) {
                    out = arg.substring("--out=".length());
                }
            }
            if (!mode.equals("direct") && !mode.equals("attach") && !mode.equals("hook")) {
                throw new IllegalArgumentException("--mode must be direct, attach or hook");
            }
            if (tag.isEmpty()) {
                tag = mode;
            }
            return new Config(mode, trials, tag, out);
        }
    }
}
