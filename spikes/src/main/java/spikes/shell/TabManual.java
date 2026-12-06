package spikes.shell;

import spikes.win.Win32;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;

/**
 * Read-only manual tab check. Waits a few seconds so the user can click the Explorer tab that
 * should be tested, then prints one JSON line describing the foreground window, the active tab
 * name the spike would use, the number of matching Shell windows, and the selection that
 * {@link ShellSelection#selectionForActive(long)} returns.
 *
 * <p>No input is synthesised and nothing is selected or opened. Run it once per tab.</p>
 */
public final class TabManual {
    public static void main(String[] args) throws Exception {
        int delaySeconds = 5;
        String out = "spikes/results/manual-tabs.jsonl";
        for (String arg : args) {
            if (arg.startsWith("--delay=")) {
                delaySeconds = Math.max(1, Math.min(60, Integer.parseInt(arg.substring("--delay=".length()))));
            } else if (arg.startsWith("--out=")) {
                out = arg.substring("--out=".length());
            }
        }

        System.err.println("Manual tab check");
        System.err.println("Click the Explorer tab you want to test NOW and leave that window in front.");
        for (int i = delaySeconds; i > 0; i--) {
            System.err.println("  reading in " + i + "s ...");
            Thread.sleep(1000);
        }
        System.err.flush();

        String timestamp = Instant.now().toString();
        var foreground = Win32.foreground();
        long hwnd = Win32.handle(foreground);
        String className = foreground == null ? "" : Win32.className(foreground);
        String title = foreground == null ? "" : Win32.title(foreground);

        StringBuilder json = new StringBuilder(1024);
        json.append("{\"test\":\"manual-tabs\",\"timestamp\":").append(Json.str(timestamp))
                .append(",\"foregroundHwnd\":").append(hwnd)
                .append(",\"foregroundClass\":").append(Json.str(className))
                .append(",\"foregroundTitle\":").append(Json.str(title))
                .append(",\"isExplorer\":").append(Win32.isExplorerWindow(foreground));

        try (ShellSelection shell = new ShellSelection()) {
            ShellSelection.SelectionResult result = shell.selectionForActive(hwnd, false);
            json.append(",\"activeTab\":").append(Json.str(result.activeTab()))
                    .append(",\"candidateTabs\":").append(result.candidateTabs())
                    .append(",\"count\":").append(result.items().size())
                    .append(",\"error\":").append(Json.str(result.error()));

            if (result.items().isEmpty()) {
                json.append(",\"first\":null,\"last\":null");
            } else {
                json.append(",\"first\":").append(Json.str(result.items().get(0).path()));
                json.append(",\"last\":")
                        .append(Json.str(result.items().get(result.items().size() - 1).path()));
            }

            json.append(",\"windows\":[");
            var windows = shell.windows();
            for (int i = 0; i < windows.size(); i++) {
                if (i > 0) {
                    json.append(',');
                }
                var w = windows.get(i);
                json.append("{\"hwnd\":").append(w.hwnd())
                        .append(",\"name\":").append(Json.str(w.locationName()))
                        .append(",\"url\":").append(Json.str(w.locationUrl()))
                        .append(",\"selected\":").append(w.selectedCount())
                        .append(",\"error\":").append(Json.str(w.error()))
                        .append('}');
            }
            json.append(']');
        } catch (Throwable t) {
            json.append(",\"error\":").append(Json.str(t.getClass().getSimpleName() + ": " + t.getMessage()));
        }

        json.append('}');
        String line = json.toString();
        System.out.println(line);
        System.out.flush();

        try {
            Path path = Path.of(out);
            Path parent = path.toAbsolutePath().getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Files.writeString(path, line + System.lineSeparator(), StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            System.err.println("Could not write " + out + ": " + e);
        }
    }
}
