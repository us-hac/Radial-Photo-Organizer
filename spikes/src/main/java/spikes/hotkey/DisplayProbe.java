package spikes.hotkey;

import com.sun.jna.platform.win32.User32;
import com.sun.jna.platform.win32.WinDef;
import javafx.application.Platform;
import javafx.geometry.Rectangle2D;
import javafx.stage.Screen;
import spikes.shell.Json;

import java.util.concurrent.CountDownLatch;

/**
 * Read-only display probe for C1 placement. Prints the JavaFX logical screen, the output scale,
 * the raw Win32 cursor position and the resulting logical pointer position. It also applies the
 * production clamp rule to the four screen corners so edge behaviour can be checked without
 * showing a window.
 */
public final class DisplayProbe {
    public static void main(String[] args) throws Exception {
        CountDownLatch ready = new CountDownLatch(1);
        Platform.startup(ready::countDown);
        ready.await();
        try {
            Screen screen = Screen.getPrimary();
            Rectangle2D bounds = screen.getBounds();
            Rectangle2D visual = screen.getVisualBounds();
            double scale = screen.getOutputScaleX();
            WinDef.POINT p = new WinDef.POINT();
            boolean gotCursor = User32.INSTANCE.GetCursorPos(p);
            double logicalX = p.x / scale;
            double logicalY = p.y / scale;

            System.out.println("{\"test\":\"display\",\"screens\":" + Screen.getScreens().size()
                    + ",\"javafxBounds\":\"" + bounds.getWidth() + "x" + bounds.getHeight()
                    + "\",\"javafxVisualBounds\":\"" + visual.getWidth() + "x" + visual.getHeight()
                    + "\",\"visualMin\":[" + visual.getMinX() + "," + visual.getMinY() + "]"
                    + ",\"outputScale\":" + scale
                    + ",\"win32Cursor\":[" + p.x + "," + p.y + "]"
                    + ",\"cursorOk\":" + gotCursor
                    + ",\"logicalCursor\":[" + round(logicalX) + "," + round(logicalY) + "]"
                    + ",\"impliedPhysical\":\"" + Math.round(bounds.getWidth() * scale) + "x"
                    + Math.round(bounds.getHeight() * scale) + "\"}");

            // Same clamp the production RadialMenuController uses (OUTER_RADIUS = 130).
            double radius = 130;
            for (String corner : new String[]{"top-left", "top-right", "bottom-left", "bottom-right"}) {
                double px = corner.contains("right") ? visual.getWidth() - 1 : 0;
                double py = corner.contains("bottom") ? visual.getHeight() - 1 : 0;
                double cx = clampAxis(px, visual.getWidth(), radius);
                double cy = clampAxis(py, visual.getHeight(), radius);
                System.out.println("{\"test\":\"clamp\",\"corner\":\"" + corner + "\",\"pointer\":["
                        + px + "," + py + "],\"centre\":[" + cx + "," + cy + "]"
                        + ",\"menuRect\":\"[" + (cx - radius) + "," + (cy - radius) + ","
                        + (cx + radius) + "," + (cy + radius) + "]\",\"inside\":"
                        + (cx - radius >= 0 && cy - radius >= 0
                        && cx + radius <= visual.getWidth() && cy + radius <= visual.getHeight()) + "}");
            }
            System.out.println("{\"test\":\"multi-monitor\",\"note\":\""
                    + Json.escape("only one screen present; per-screen scale untested") + "\"}");
        } finally {
            Platform.exit();
        }
    }

    private static double clampAxis(double pointer, double length, double radius) {
        if (length <= radius * 2) {
            return length / 2;
        }
        return Math.max(radius, Math.min(length - radius, pointer));
    }

    private static double round(double v) {
        return Math.round(v * 100.0) / 100.0;
    }
}
