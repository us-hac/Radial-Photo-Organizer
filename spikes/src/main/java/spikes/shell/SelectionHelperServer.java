package spikes.shell;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;

/**
 * Long-running JNA helper process. Protocol: "select [hwnd]" on stdin, one JSON line on stdout;
 * omitting hwnd means the current foreground window. "quit" exits.
 */
public final class SelectionHelperServer {
    public static void main(String[] args) throws Exception {
        ShellSelection shell = new ShellSelection();
        BufferedReader in = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
        Writer out = new OutputStreamWriter(System.out, StandardCharsets.UTF_8);
        String line;
        while ((line = in.readLine()) != null) {
            String trimmed = line.trim();
            if (trimmed.equals("quit")) {
                break;
            }
            if (!trimmed.startsWith("select")) {
                continue;
            }
            long requestedHwnd = 0;
            String[] parts = trimmed.split("\\s+");
            if (parts.length > 1) {
                try {
                    requestedHwnd = Long.parseLong(parts[1]);
                } catch (NumberFormatException ignored) {
                    requestedHwnd = 0;
                }
            }
            long hwnd = requestedHwnd != 0 ? requestedHwnd : spikes.win.Win32.handle(spikes.win.Win32.foreground());
            long start = System.nanoTime();
            ShellSelection.SelectionResult result = shell.selectionForActive(hwnd);
            long elapsed = (System.nanoTime() - start) / 1_000_000;
            out.write("{\"count\":" + result.items().size()
                    + ",\"hwnd\":" + hwnd
                    + ",\"activeTab\":\"" + Json.escape(result.activeTab())
                    + "\",\"candidates\":" + result.candidateTabs()
                    + ",\"internalMs\":" + elapsed
                    + ",\"error\":" + (result.error() == null ? "null" : "\"" + Json.escape(result.error()) + "\"")
                    + ",\"firstPath\":"
                    + (result.items().isEmpty() ? "null" : "\"" + Json.escape(result.items().get(0).path()) + "\"")
                    + "}");
            out.write("\n");
            out.flush();
        }
        shell.close();
    }
}
