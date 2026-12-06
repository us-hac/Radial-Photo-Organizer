package spikes.hotkey;

import javafx.application.Application;

/**
 * Launcher that does not extend Application, so JavaFX can be started from the classpath
 * without the "JavaFX runtime components are missing" check.
 */
public final class OverlayMain {
    public static void main(String[] args) {
        Application.launch(OverlayProbe.class, args);
    }
}
