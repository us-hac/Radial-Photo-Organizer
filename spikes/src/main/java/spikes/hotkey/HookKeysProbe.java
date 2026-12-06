package spikes.hotkey;

import com.radialorganizer.radial.RadialMenuController;
import com.radialorganizer.radial.RadialSlot;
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
import com.sun.jna.platform.win32.WinUser.KBDLLHOOKSTRUCT;
import com.sun.jna.platform.win32.WinUser.MSG;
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
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Alternative focus model: the overlay never takes focus. A WH_KEYBOARD_LL hook is installed only
 * while the menu is open and consumes only its own navigation keys (W/A/S/D, arrows, Enter, Esc).
 * Explorer keeps foreground and selection; every other key passes through untouched.
 */
public final class HookKeysProbe extends Application {
    private static final String TITLE = "radial-hookkeys-spike";
    private static final int WH_KEYBOARD_LL = 13;
    private static final int WM_KEYDOWN = 0x0100;
    private static final int WM_KEYUP = 0x0101;
    private static final int WM_SYSKEYDOWN = 0x0104;
    private static final int WM_SYSKEYUP = 0x0105;

    private static final Set<Integer> CONSUMED = Set.of(
            0x57, 0x41, 0x53, 0x44, // W A S D
            0x25, 0x26, 0x27, 0x28, // arrows
            0x0D, 0x1B);            // Enter, Esc

    private Stage stage;
    private StackPane root;
    private RadialMenuController controller;
    private volatile boolean menuOpen;
    private volatile HHOOK hook;
    private volatile HWND explorerHwnd;
    private final AtomicReference<Integer> chosen = new AtomicReference<>();
    private final AtomicInteger cancelled = new AtomicInteger();

    public static void main(String[] args) {
        launch(args);
    }

    @Override
    public void start(Stage primary) {
        Platform.setImplicitExit(false);
        stage = new Stage(StageStyle.TRANSPARENT);
        stage.setTitle(TITLE);
        stage.setAlwaysOnTop(true);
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
        controller = new RadialMenuController();
        controller.setOverlay(root);
        Thread worker = new Thread(this::run, "hookkeys-trials");
        worker.setDaemon(true);
        worker.start();
    }

    private void run() {
        HWND original = Win32.foreground();
        HWND explorer = null;
        try {
            explorer = prepareExplorerSelection();
            if (explorer == null) {
                System.out.println("{\"error\":\"could not prepare selection\"}");
                return;
            }
            explorerHwnd = explorer;
            int expected = selectionCount(explorer);
            int chosenOk = 0;
            int keptForeground = 0;
            int selectionKept = 0;
            int overlayNeverFocused = 0;
            CountDownLatch hookReady = new CountDownLatch(1);
            AtomicReference<Throwable> hookError = new AtomicReference<>();
            Platform.runLater(() -> {
                try {
                    hook = User32.INSTANCE.SetWindowsHookEx(WH_KEYBOARD_LL, (HookProc) (nCode, wParam, lParam) -> {
                        if (nCode >= 0 && menuOpen) {
                            int msg = wParam.intValue();
                            if (msg == WM_KEYDOWN || msg == WM_SYSKEYDOWN
                                    || msg == WM_KEYUP || msg == WM_SYSKEYUP) {
                                // KBDLLHOOKSTRUCT starts with DWORD vkCode.
                                int vk = new com.sun.jna.Pointer(lParam.longValue()).getInt(0);
                                if (CONSUMED.contains(vk) && (msg == WM_KEYDOWN || msg == WM_SYSKEYDOWN)) {
                                    Platform.runLater(() -> handleKey(vk));
                                    return new LRESULT(1);
                                }
                                if (CONSUMED.contains(vk)) {
                                    return new LRESULT(1);
                                }
                            }
                        }
                        return User32.INSTANCE.CallNextHookEx(hook, nCode, wParam, lParam);
                    }, null, 0);
                } catch (Throwable t) {
                    hookError.set(t);
                } finally {
                    hookReady.countDown();
                }
            });
            hookReady.await(3, TimeUnit.SECONDS);
            if (hook == null) {
                System.out.println("{\"error\":\"keyboard hook failed\",\"detail\":\""
                        + Json.escape(String.valueOf(hookError.get())) + "\"}");
                return;
            }
            System.out.println("{\"setup\":\"keyboard-hook\",\"ok\":true,\"consumedKeys\":\"WASD arrows Enter Esc\"}");

            for (int i = 0; i < 10; i++) {
                chosen.set(null);
                cancelled.set(0);
                ExplorerControl.focus(explorer);
                movePointerToWindow(explorer);
                CountDownLatch opened = new CountDownLatch(1);
                Platform.runLater(() -> {
                    stage.show();
                    // Let any activation settle, then hand focus back before the menu installs its
                    // focus listener, so opening does not count as "focus lost".
                    sleep(150);
                    ExplorerControl.focus(explorerHwnd);
                    openMenu();
                    opened.countDown();
                });
                opened.await(3, TimeUnit.SECONDS);
                // Menu is visible; put Explorer back in front. Overlay must not take focus.
                boolean focusExplorer = ExplorerControl.focus(explorer);
                sleep(150);
                boolean fgIsExplorer = Win32.handle(Win32.foreground()) == Win32.handle(explorer);
                boolean overlayFocused = stage.isFocused();
                if (fgIsExplorer) {
                    keptForeground++;
                }
                if (!overlayFocused) {
                    overlayNeverFocused++;
                }
                if (!fgIsExplorer) {
                    // Never send navigation keys unless Explorer is the key target.
                    Platform.runLater(stage::hide);
                    sleep(150);
                    continue;
                }
                Keys.key(Keys.VK_D, false);
                Keys.key(Keys.VK_D, true);
                sleep(150);
                Keys.key(Keys.VK_RETURN, false);
                Keys.key(Keys.VK_RETURN, true);
                sleep(350);
                Integer selected = chosen.get();
                if (selected != null && selected == 1) {
                    chosenOk++;
                }
                System.out.println("{\"hook-trial\":" + i + ",\"chosen\":" + selected
                        + ",\"cancelled\":" + cancelled.get() + ",\"menuOpen\":" + menuOpen
                        + ",\"stageFocused\":" + stage.isFocused()
                        + ",\"cancelledAtKey\":false}");
                Platform.runLater(stage::hide);
                menuOpen = false;
                sleep(150);
                ExplorerControl.focus(explorer);
                if (selectionCount(explorer) == expected) {
                    selectionKept++;
                }
                sleep(60);
            }
            System.out.println("{\"test\":\"overlay-hook-keys\",\"trials\":10"
                    + ",\"chosen\":" + chosenOk + ",\"explorerStayedForeground\":" + keptForeground
                    + ",\"overlayNeverFocused\":" + overlayNeverFocused
                    + ",\"selectionIntact\":" + selectionKept + "}");
        } catch (Throwable t) {
            System.out.println("{\"error\":\"" + Json.escape(String.valueOf(t)) + "\"}");
            t.printStackTrace();
        } finally {
            Platform.runLater(() -> {
                if (hook != null) {
                    User32.INSTANCE.UnhookWindowsHookEx(hook);
                    hook = null;
                }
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

    private void openMenu() {
        var bounds = Screen.getPrimary().getVisualBounds();
        stage.setX(bounds.getMinX());
        stage.setY(bounds.getMinY());
        POINT p = new POINT();
        User32.INSTANCE.GetCursorPos(p);
        double scale = Screen.getPrimary().getOutputScaleX();
        List<RadialSlot> slots = List.of(
                RadialSlot.of(0, "Album A"),
                RadialSlot.of(1, "Album B"),
                RadialSlot.of(2, "Album C"),
                RadialSlot.of(3, "Album D"));
        menuOpen = true;
        controller.open(p.x / scale, p.y / scale, slots, 10, false,
                s -> {
                    chosen.set(s.position());
                    stage.hide();
                    menuOpen = false;
                },
                () -> {
                    cancelled.incrementAndGet();
                    stage.hide();
                    menuOpen = false;
                });
    }

    private void handleKey(int vk) {
        if (!menuOpen) {
            return;
        }
        javafx.scene.input.KeyCode code = switch (vk) {
            case 0x57 -> javafx.scene.input.KeyCode.W;
            case 0x41 -> javafx.scene.input.KeyCode.A;
            case 0x53 -> javafx.scene.input.KeyCode.S;
            case 0x44 -> javafx.scene.input.KeyCode.D;
            case 0x26 -> javafx.scene.input.KeyCode.UP;
            case 0x28 -> javafx.scene.input.KeyCode.DOWN;
            case 0x25 -> javafx.scene.input.KeyCode.LEFT;
            case 0x27 -> javafx.scene.input.KeyCode.RIGHT;
            case 0x0D -> javafx.scene.input.KeyCode.ENTER;
            case 0x1B -> javafx.scene.input.KeyCode.ESCAPE;
            default -> null;
        };
        if (code == null) {
            return;
        }
        javafx.event.Event.fireEvent(stage.getScene(), new javafx.scene.input.KeyEvent(
                javafx.scene.input.KeyEvent.KEY_PRESSED, "", "", code, false, false, false, false));
    }

    private int selectionCount(HWND hwnd) {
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

    private static void movePointerToWindow(HWND hwnd) {
        WinDef.RECT r = new WinDef.RECT();
        User32.INSTANCE.GetWindowRect(hwnd, r);
        User32.INSTANCE.SetCursorPos((r.left + r.right) / 2, (r.top + r.bottom) / 2);
    }

    interface HookProc extends WinUser.HOOKPROC {
        LRESULT callback(int nCode, WPARAM wParam, LPARAM lParam);
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
