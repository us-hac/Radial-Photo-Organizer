package spikes.tray;

import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.layout.StackPane;
import javafx.stage.Stage;
import javafx.stage.StageStyle;

import java.awt.AWTException;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.MenuItem;
import java.awt.PopupMenu;
import java.awt.SystemTray;
import java.awt.TrayIcon;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Hidden JavaFX window + AWT SystemTray + file-lock single instance.
 *
 * <p>Run two copies at once to see the second one refuse to start. The first copy can auto-exit
 * with --auto-exit-ms=N for unattended checks.</p>
 */
public final class TrayProbe {
    private static final Path LOCK = Path.of(System.getProperty("java.io.tmpdir"), "radial-spike-single.lock");
    private static FileChannel lockChannel;
    private static FileLock lock;
    private static TrayIcon trayIcon;
    private static final AtomicBoolean paused = new AtomicBoolean();
    private static Stage stage;

    public static void main(String[] args) {
        long autoExit = parseAutoExit(args);
        if (!acquireSingleInstance()) {
            System.out.println("{\"singleInstance\":false,\"action\":\"exit\",\"lock\":\""
                    + LOCK.toString().replace("\\", "\\\\") + "\"}");
            return;
        }
        System.out.println("{\"singleInstance\":true,\"lock\":\""
                + LOCK.toString().replace("\\", "\\\\") + "\"}");

        Platform.setImplicitExit(false);
        Platform.startup(() -> {
            stage = new Stage(StageStyle.DECORATED);
            stage.setTitle("tray spike hidden main window");
            stage.setScene(new Scene(new StackPane(new Label("main window")), 320, 180));
            stage.show();
            stage.hide();
            System.out.println("{\"hiddenMainWindow\":true,\"showing\":" + stage.isShowing()
                    + ",\"implicitExit\":false}");
            installTray();
        });
        if (autoExit > 0) {
            Thread t = new Thread(() -> {
                sleep(autoExit);
                System.out.println("{\"action\":\"auto-exit\"}");
                shutdown(0);
            }, "auto-exit");
            t.setDaemon(true);
            t.start();
        }
    }

    private static void installTray() {
        if (!SystemTray.isSupported()) {
            System.out.println("{\"tray\":{\"supported\":false}}");
            return;
        }
        try {
            PopupMenu menu = new PopupMenu();
            MenuItem open = new MenuItem("Open");
            MenuItem pause = new MenuItem("Pause shortcut");
            MenuItem exit = new MenuItem("Exit");
            open.addActionListener(e -> Platform.runLater(() -> {
                stage.show();
                stage.toFront();
                System.out.println("{\"trayAction\":\"open\"}");
            }));
            pause.addActionListener(e -> {
                boolean nowPaused = paused.get() ^ true;
                paused.set(nowPaused);
                pause.setLabel(nowPaused ? "Resume shortcut" : "Pause shortcut");
                System.out.println("{\"trayAction\":\"pause\",\"paused\":" + nowPaused + "}");
            });
            exit.addActionListener(e -> shutdown(0));
            menu.add(open);
            menu.add(pause);
            menu.addSeparator();
            menu.add(exit);

            trayIcon = new TrayIcon(icon(), "Radial Photo Organizer (spike)", menu);
            trayIcon.setImageAutoSize(true);
            trayIcon.addActionListener(e -> Platform.runLater(() -> {
                stage.show();
                stage.toFront();
                System.out.println("{\"trayAction\":\"double-click-open\"}");
            }));
            SystemTray.getSystemTray().add(trayIcon);
            System.out.println("{\"tray\":{\"supported\":true,\"icons\":"
                    + SystemTray.getSystemTray().getTrayIcons().length
                    + ",\"jdk\":\"" + System.getProperty("java.version") + "\"}}");
        } catch (AWTException | RuntimeException e) {
            System.out.println("{\"tray\":{\"supported\":true,\"error\":\"" + e + "\"}}");
        }
    }

    private static BufferedImage icon() {
        BufferedImage image = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        g.setColor(new Color(70, 130, 220));
        g.fillOval(1, 1, 14, 14);
        g.setColor(Color.WHITE);
        g.fillOval(5, 5, 6, 6);
        g.dispose();
        return image;
    }

    private static boolean acquireSingleInstance() {
        try {
            Files.createDirectories(LOCK.getParent());
            lockChannel = FileChannel.open(LOCK, StandardOpenOption.CREATE, StandardOpenOption.WRITE);
            lock = lockChannel.tryLock();
            if (lock == null) {
                lockChannel.close();
                return false;
            }
            return true;
        } catch (IOException e) {
            System.out.println("{\"singleInstance\":\"error\",\"detail\":\"" + e + "\"}");
            return false;
        }
    }

    private static void shutdown(int code) {
        try {
            if (trayIcon != null) {
                SystemTray.getSystemTray().remove(trayIcon);
            }
        } catch (Throwable ignored) {
        }
        try {
            if (lock != null && lock.isValid()) {
                lock.release();
            }
            if (lockChannel != null) {
                lockChannel.close();
            }
            Files.deleteIfExists(LOCK);
        } catch (Throwable ignored) {
        }
        Platform.exit();
        System.exit(code);
    }

    private static long parseAutoExit(String[] args) {
        for (String a : args) {
            if (a.startsWith("--auto-exit-ms=")) {
                try {
                    return Long.parseLong(a.substring("--auto-exit-ms=".length()));
                } catch (NumberFormatException ignored) {
                    return 0;
                }
            }
        }
        return 0;
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
