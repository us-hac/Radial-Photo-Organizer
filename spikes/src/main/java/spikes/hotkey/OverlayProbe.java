package spikes.hotkey;

import com.radialorganizer.radial.RadialMenuConfig;
import com.radialorganizer.radial.RadialMenuController;
import com.radialorganizer.radial.RadialSlot;
import com.sun.jna.platform.win32.User32;
import com.sun.jna.platform.win32.WinDef;
import com.sun.jna.platform.win32.WinDef.HWND;
import com.sun.jna.platform.win32.WinDef.POINT;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.stage.Screen;
import javafx.stage.Stage;
import javafx.stage.StageStyle;
import spikes.shell.Json;
import spikes.shell.ShellSelection;
import spikes.win.ExplorerControl;
import spikes.win.ExplorerLauncher;
import spikes.win.Keys;
import spikes.win.Win32;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Hosts the real RadialMenu in a transparent, undecorated, always-on-top JavaFX stage centred on
 * the pointer, triggered by RegisterHotKey over a selected Explorer window.
 *
 * <p>Focus strategies are compared: (a) plain show/requestFocus, (b) AttachThreadInput +
 * SetForegroundWindow. Every synthetic key is sent only after confirming the overlay owns the
 * foreground, so a failed focus never types into Explorer or another app.</p>
 */
public final class OverlayProbe extends Application {
    private static final String TITLE = "radial-overlay-spike";
    private static final int MOD_CONTROL_ALT = HotkeyProbe.MOD_CONTROL | HotkeyProbe.MOD_ALT;
    private static final int VK_F9 = 0x78;

    private Stage stage;
    private StackPane root;
    private RadialMenuController controller;
    private HWND overlayHwnd;
    private long stageHwnd;
    private volatile long chordSentAt;
    private final AtomicReference<Integer> chosen = new AtomicReference<>();
    private final AtomicInteger cancelled = new AtomicInteger();
    private final AtomicReference<String> mode = new AtomicReference<>("direct");

    private HotkeyProbe.RegisterHotKeyLoop hotkey;

    public static void main(String[] args) {
        launch(args);
    }

    @Override
    public void start(Stage primary) {
        Platform.setImplicitExit(false);
        stage = new Stage(StageStyle.TRANSPARENT);
        stage.setTitle(TITLE);
        stage.setAlwaysOnTop(true);
        stage.setResizable(false);
        root = new StackPane();
        root.setStyle("-fx-background-color: transparent;");
        var bounds = Screen.getPrimary().getVisualBounds();
        Scene scene = new Scene(root, bounds.getWidth(), bounds.getHeight(), Color.TRANSPARENT);
        try {
            File css = new File("../src/main/resources/css/dark-theme.css");
            if (css.isFile()) {
                scene.getStylesheets().add(css.toURI().toString());
            }
        } catch (Throwable ignored) {
        }
        stage.setScene(scene);
        stage.setX(bounds.getMinX());
        stage.setY(bounds.getMinY());
        controller = new RadialMenuController();
        controller.setOverlay(root);

        Thread worker = new Thread(this::runTrials, "overlay-trials");
        worker.setDaemon(true);
        worker.start();
    }

    private void runTrials() {
        HWND original = Win32.foreground();
        HWND explorer = null;
        try {
            explorer = prepareExplorerSelection();
            if (explorer == null) {
                emit("setup", false, "could not prepare an Explorer selection");
                return;
            }
            System.out.println("{\"setup\":\"explorer-selection\",\"hwnd\":" + Win32.handle(explorer)
                    + ",\"count\":" + selectionCount(explorer) + "}");

            hotkey = new HotkeyProbe.RegisterHotKeyLoop(MOD_CONTROL_ALT | HotkeyProbe.MOD_NOREPEAT, VK_F9);
            boolean hotkeyOk = hotkey.start();
            System.out.println("{\"setup\":\"register-hotkey\",\"ok\":" + hotkeyOk + "}");
            if (!hotkeyOk) {
                return;
            }

            runFocusTrials(explorer, "direct", 20, false);
            runFocusTrials(explorer, "attach", 20, true);
            runCancelTrials(explorer, 10);
        } catch (Throwable t) {
            System.out.println("{\"error\":\"" + Json.escape(String.valueOf(t)) + "\"}");
            t.printStackTrace();
        } finally {
            if (hotkey != null) {
                hotkey.stop();
            }
            Platform.runLater(() -> {
                stage.hide();
                Platform.exit();
            });
            if (explorer != null) {
                ExplorerLauncher.close(Win32.handle(explorer));
            }
            Keys.releaseModifiers();
            ExplorerControl.focus(original);
        }
    }

    private void runFocusTrials(HWND explorer, String strategy, int trials, boolean attach) throws Exception {
        mode.set(strategy);
        int focused = 0;
        int chosenOk = 0;
        int selectionKept = 0;
        int returned = 0;
        List<Double> hotkeyToFocus = new ArrayList<>();
        List<Double> showToFocus = new ArrayList<>();
        List<String> failures = new ArrayList<>();
        int expected = selectionCount(explorer);

        for (int i = 0; i < trials; i++) {
            int position = i % 4; // W A S D / arrows alternate: Right, Bottom, Left, Top
            chosen.set(null);
            ExplorerControl.focus(explorer);
            movePointerToWindow(explorer);
            long hotkeyAt = System.currentTimeMillis();
            sendTrigger();
            Long hotkeyLatency = hotkey.next(2000);
            if (hotkeyLatency == null) {
                failures.add("trial " + i + ": hotkey did not fire");
                continue;
            }
            long showAt = System.nanoTime();
            CountDownLatch opened = new CountDownLatch(1);
            AtomicReference<Boolean> focusedNow = new AtomicReference<>(false);
            int slot = position;
            Platform.runLater(() -> {
                openOverlay(slot);
                if (attach) {
                    attachForeground();
                }
                long deadline = System.currentTimeMillis() + 1500;
                while (System.currentTimeMillis() < deadline) {
                    if (isOverlayFocused()) {
                        focusedNow.set(true);
                        break;
                    }
                    sleep(20);
                }
                if (focusedNow.get()) {
                    hotkeyToFocus.add((System.currentTimeMillis() - chordSentAt) / 1.0);
                    showToFocus.add((System.nanoTime() - showAt) / 1_000_000.0);
                }
                opened.countDown();
            });
            opened.await(4, TimeUnit.SECONDS);
            boolean wasFocused = focusedNow.get();
            if (wasFocused) {
                focused++;
                Keys.key(keyFor(slot), false);
                Keys.key(keyFor(slot), true);
                sleep(120);
                Keys.key(Keys.VK_RETURN, false);
                Keys.key(Keys.VK_RETURN, true);
                sleep(350);
            } else {
                failures.add("trial " + i + ": focus not acquired");
                Platform.runLater(stage::hide);
                sleep(200);
            }
            Integer selected = chosen.get();
            if (selected != null && selected == slot) {
                chosenOk++;
            } else if (wasFocused) {
                failures.add("trial " + i + ": chosen=" + selected + " expected=" + slot);
            }
            Platform.runLater(stage::hide);
            sleep(150);
            ExplorerControl.focus(explorer);
            sleep(80);
            if (Win32.handle(Win32.foreground()) == Win32.handle(explorer)) {
                returned++;
            } else {
                failures.add("trial " + i + ": focus did not return to Explorer");
            }
            if (selectionCount(explorer) == expected) {
                selectionKept++;
            } else {
                failures.add("trial " + i + ": selection changed");
            }
            sleep(60);
        }

        System.out.println("{\"test\":\"overlay-focus\",\"strategy\":\"" + strategy + "\",\"trials\":" + trials
                + ",\"focused\":" + focused + ",\"chosen\":" + chosenOk
                + ",\"selectionIntact\":" + selectionKept + ",\"focusReturned\":" + returned
                + ",\"medianHotkeyToFocusMs\":" + median(hotkeyToFocus)
                + ",\"medianShowToFocusMs\":" + median(showToFocus)
                + ",\"failures\":" + failures + "}");
    }

    private void runCancelTrials(HWND explorer, int trials) throws Exception {
        int cancelledOk = 0;
        int selectionKept = 0;
        int expected = selectionCount(explorer);
        for (int i = 0; i < trials; i++) {
            chosen.set(null);
            cancelled.set(0);
            ExplorerControl.focus(explorer);
            movePointerToWindow(explorer);
            sendTrigger();
            if (hotkey.next(2000) == null) {
                continue;
            }
            CountDownLatch opened = new CountDownLatch(1);
            Platform.runLater(() -> {
                openOverlay(1);
                attachForeground();
                long deadline = System.currentTimeMillis() + 1500;
                while (System.currentTimeMillis() < deadline && !isOverlayFocused()) {
                    sleep(20);
                }
                opened.countDown();
            });
            opened.await(4, TimeUnit.SECONDS);
            if (isOverlayFocused()) {
                Keys.press(Keys.VK_ESCAPE);
                sleep(300);
                if (cancelled.get() > 0 && chosen.get() == null) {
                    cancelledOk++;
                }
            }
            Platform.runLater(stage::hide);
            sleep(150);
            ExplorerControl.focus(explorer);
            if (selectionCount(explorer) == expected) {
                selectionKept++;
            }
        }
        System.out.println("{\"test\":\"overlay-escape\",\"trials\":" + trials
                + ",\"cancelled\":" + cancelledOk + ",\"selectionIntact\":" + selectionKept + "}");
    }

    /** Called on the FX thread. */
    private void openOverlay(int slot) {
        var bounds = Screen.getPrimary().getVisualBounds();
        stage.setX(bounds.getMinX());
        stage.setY(bounds.getMinY());
        stage.show();
        stage.toFront();
        stage.requestFocus();
        if (overlayHwnd == null) {
            HWND h = User32.INSTANCE.FindWindow(null, TITLE);
            if (h != null) {
                overlayHwnd = h;
                int ex = User32.INSTANCE.GetWindowLong(h, -20);
                System.out.println("{\"overlay-window\":true,\"hwnd\":" + Win32.handle(h)
                        + ",\"exStyle\":\"0x" + Integer.toHexString(ex) + "\""
                        + ",\"toolWindow\":" + ((ex & 0x80) != 0)
                        + ",\"appWindow\":" + ((ex & 0x40000) != 0)
                        + ",\"noActivate\":" + ((ex & 0x08000000) != 0) + "}");
            }
        }
        stageHwnd = Win32.handle(User32.INSTANCE.FindWindow(null, TITLE));
        POINT p = new POINT();
        User32.INSTANCE.GetCursorPos(p);
        double scale = Screen.getPrimary().getOutputScaleX();
        double localX = p.x / scale - bounds.getMinX();
        double localY = p.y / scale - bounds.getMinY();
        List<RadialSlot> slots = List.of(
                RadialSlot.of(0, "Album A"),
                RadialSlot.of(1, "Album B"),
                RadialSlot.of(2, "Album C"),
                RadialSlot.of(3, "Album D"));
        controller.open(localX, localY, slots, 10, false,
                s -> {
                    chosen.set(s.position());
                    stage.hide();
                },
                () -> {
                    cancelled.incrementAndGet();
                    stage.hide();
                });
    }

    private void attachForeground() {
        HWND fg = Win32.foreground();
        HWND target = User32.INSTANCE.FindWindow(null, TITLE);
        if (target == null) {
            return;
        }
        int self = com.sun.jna.platform.win32.Kernel32.INSTANCE.GetCurrentThreadId();
        int fgThread = Win32.threadOf(fg);
        int targetThread = Win32.threadOf(target);
        boolean a1 = fgThread != 0 && User32.INSTANCE.AttachThreadInput(
                new WinDef.DWORD(self), new WinDef.DWORD(fgThread), true);
        boolean a2 = targetThread != 0 && targetThread != fgThread && User32.INSTANCE.AttachThreadInput(
                new WinDef.DWORD(self), new WinDef.DWORD(targetThread), true);
        try {
            User32.INSTANCE.BringWindowToTop(target);
            User32.INSTANCE.SetForegroundWindow(target);
            User32.INSTANCE.SetFocus(target);
            if (stage != null) {
                stage.requestFocus();
            }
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

    private boolean isOverlayFocused() {
        if (!stage.isShowing() || !stage.isFocused()) {
            return false;
        }
        long current = Win32.handle(User32.INSTANCE.FindWindow(null, TITLE));
        return current != 0 && Win32.handle(Win32.foreground()) == current;
    }

    private int selectionCount(HWND hwnd) {
        if (hwnd == null) {
            return -1;
        }
        try (ShellSelection s = new ShellSelection()) {
            return s.selectionForActive(Win32.handle(hwnd)).items().size();
        }
    }

    private HWND prepareExplorerSelection() {
        HWND original = Win32.foreground();
        ShellSelection.WindowInfo window = ExplorerLauncher.openFolder("C:\\dev\\spike-testdata\\ten");
        if (window == null) {
            return null;
        }
        HWND h = Win32.hwnd(window.hwnd());
        if (!ExplorerControl.focus(h) || !ExplorerControl.clickItemsAreaIfFocused(h)
                || !ExplorerControl.selectAllIfFocused(h)) {
            ExplorerLauncher.close(window.hwnd());
            ExplorerControl.focus(original);
            return null;
        }
        return h;
    }

    private void movePointerToWindow(HWND hwnd) {
        WinDef.RECT r = new WinDef.RECT();
        User32.INSTANCE.GetWindowRect(hwnd, r);
        User32.INSTANCE.SetCursorPos((r.left + r.right) / 2, (r.top + r.bottom) / 2);
    }

    private void sendTrigger() {
        if (Win32.handle(Win32.foreground()) == stageHwnd) {
            return;
        }
        chordSentAt = System.currentTimeMillis();
        Keys.key(Keys.VK_CONTROL, false);
        Keys.key(Keys.VK_MENU, false);
        Keys.press(VK_F9);
        Keys.key(Keys.VK_MENU, true);
        Keys.key(Keys.VK_CONTROL, true);
    }

    private static int keyFor(int position) {
        return switch (position) {
            case 0 -> Keys.VK_W;
            case 1 -> Keys.VK_D;
            case 2 -> Keys.VK_S;
            default -> Keys.VK_A;
        };
    }

    private static Double median(List<Double> values) {
        if (values.isEmpty()) {
            return null;
        }
        List<Double> sorted = new ArrayList<>(values);
        sorted.sort(Double::compare);
        int mid = sorted.size() / 2;
        double m = sorted.size() % 2 == 1 ? sorted.get(mid) : (sorted.get(mid - 1) + sorted.get(mid)) / 2.0;
        return Math.round(m * 100.0) / 100.0;
    }

    private static void emit(String name, boolean ok, String note) {
        System.out.println("{\"case\":\"" + name + "\",\"ok\":" + ok + ",\"note\":\""
                + Json.escape(note) + "\"}");
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
