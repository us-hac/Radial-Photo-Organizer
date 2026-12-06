package spikes.shell;

import com.sun.jna.platform.win32.WinDef.HWND;
import spikes.win.ExplorerControl;
import spikes.win.ExplorerLauncher;
import spikes.win.Win32;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.IntSupplier;

/**
 * Latency comparison for the selection transports. Each run opens its own Explorer window via
 * explorer.exe /select, (no keystrokes). Multi-selection is added with a single guarded Ctrl+A
 * that is only sent while the test window is foreground, and the previous foreground window is
 * restored afterwards. The measured calls only read.
 *
 * Usage: SelectionBench <folder> <single|ten|all> <expected>
 */
public final class SelectionBench {
    private static final int RUNS = 20;

    public static void main(String[] args) throws Exception {
        String folder = args.length > 0 ? args[0] : "C:\\dev\\spike-testdata\\images";
        String mode = args.length > 1 ? args[1] : "all";
        int expected = args.length > 2 ? Integer.parseInt(args[2]) : 315;

        Path first = firstFile(Path.of(folder));
        if (first == null) {
            System.out.println("{\"error\":\"no file to select in " + Json.escape(folder) + "\"}");
            return;
        }

        HWND original = Win32.foreground();
        ShellSelection.WindowInfo target = ExplorerLauncher.openSelect(first.toString());
        if (target == null) {
            System.out.println("{\"error\":\"could not open test window for " + Json.escape(first.toString()) + "\"}");
            return;
        }
        long targetHwnd = target.hwnd();
        try {
            run(folder, mode, expected, target, original);
        } finally {
            ExplorerLauncher.close(targetHwnd);
            ExplorerControl.sleep(400);
            ExplorerControl.focus(original);
        }
    }

    private static void run(String folder, String mode, int expected,
                            ShellSelection.WindowInfo target, HWND original) throws Exception {
        HWND hwnd = Win32.hwnd(target.hwnd());
        // Explorer's selected items only materialise once the window is activated. Focus it just
        // long enough for one guarded Ctrl+A, then give focus straight back. Once set, the
        // selection persists while backgrounded and the measured reads can run without focus.
        if (!ExplorerControl.focus(hwnd)) {
            System.out.println("{\"error\":\"could not focus test window for select-all\"}");
            return;
        }
        boolean clicked = ExplorerControl.clickItemsAreaIfFocused(hwnd);
        boolean ok = clicked && ExplorerControl.selectAllIfFocused(hwnd);
        ExplorerControl.focus(original);
        if (!ok) {
            System.out.println("{\"error\":\"selection setup aborted: foreground changed or focus lost\"}");
            return;
        }

        int setupCount = -1;
        try (ShellSelection probe = new ShellSelection()) {
            for (int attempt = 0; attempt < 40; attempt++) {
                setupCount = probe.selectionForActive(target.hwnd()).items().size();
                if (setupCount == expected) {
                    break;
                }
                ExplorerControl.sleep(250);
            }
        }
        System.out.println("{\"setup\":{\"path\":\"" + Json.escape(folder) + "\",\"mode\":\"" + mode
                + "\",\"expected\":" + expected + ",\"actual\":" + setupCount + "}}");
        if (setupCount != expected) {
            System.out.println("{\"error\":\"selection setup mismatch, expected " + expected
                    + " got " + setupCount + "\"}");
            return;
        }

        Path spikeDir = Path.of(System.getProperty("spike.dir", ".")).toAbsolutePath();
        String psScript = spikeDir.resolve("powershell/shell-selection.ps1").toString();
        String psHelper = spikeDir.resolve("powershell/shell-selection-helper.ps1").toString();
        String cp = System.getProperty("java.class.path");
        String javaExe = Path.of(System.getProperty("java.home"), "bin", "java.exe").toString();

        // 1. In-process JNA: cold + warm.
        ShellSelection jna = new ShellSelection();
        long coldStart = System.nanoTime();
        int coldCount = jna.selectionForActive(target.hwnd()).items().size();
        double coldMs = (System.nanoTime() - coldStart) / 1_000_000.0;
        for (int i = 0; i < 3; i++) {
            jna.selectionForActive(target.hwnd());
        }
        emit("jna-in-process", folder, expected, coldCount, coldMs, measure(expected, () ->
                jna.selectionForActive(target.hwnd()).items().size()));
        emit("jna-paths-only", folder, expected, coldCount, coldMs, measure(expected, () ->
                jna.selectionForActive(target.hwnd(), false).items().size()));
        jna.close();

        // 2. New PowerShell process per call.
        // Always pass the target HWND. Omitting it makes every helper fall back to the foreground
        // window, which by this point is the user's original window, not the test Explorer window.
        // That was the cause of the 0-item helper results in the stale bench-ten-single.jsonl.
        emit("powershell-per-call", folder, expected, -1, -1,
                measure(expected, () -> runPowerShellPerCall(psScript, target.hwnd())));

        // 3. One long-running PowerShell helper.
        Process psProcess = new ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive",
                "-ExecutionPolicy", "Bypass", "-File", psHelper)
                .redirectErrorStream(false).start();
        try {
            BufferedReader out = new BufferedReader(new InputStreamReader(psProcess.getInputStream(), StandardCharsets.UTF_8));
            Writer in = new OutputStreamWriter(psProcess.getOutputStream(), StandardCharsets.UTF_8);
            String first = exchange(in, out, "select " + target.hwnd());
            emit("powershell-helper", folder, expected, countOf(first), internalOf(first), measure(expected, () -> {
                try {
                    return countOf(exchange(in, out, "select " + target.hwnd()));
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            }));
            in.write("quit\n");
            in.flush();
            psProcess.waitFor(3, TimeUnit.SECONDS);
        } finally {
            psProcess.destroy();
        }

        // 4. One long-running JNA helper process.
        Process jnaProcess = new ProcessBuilder(javaExe, "--enable-native-access=ALL-UNNAMED",
                "-cp", cp, "spikes.shell.SelectionHelperServer").start();
        try {
            BufferedReader out = new BufferedReader(new InputStreamReader(jnaProcess.getInputStream(), StandardCharsets.UTF_8));
            Writer in = new OutputStreamWriter(jnaProcess.getOutputStream(), StandardCharsets.UTF_8);
            String first = exchange(in, out, "select " + target.hwnd());
            emit("jna-helper-process", folder, expected, countOf(first), internalOf(first), measure(expected, () -> {
                try {
                    return countOf(exchange(in, out, "select " + target.hwnd()));
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            }));
            in.write("quit\n");
            in.flush();
            jnaProcess.waitFor(3, TimeUnit.SECONDS);
        } finally {
            jnaProcess.destroy();
        }
    }

    private static Path firstFile(Path folder) throws Exception {
        try (var stream = Files.list(folder)) {
            var files = stream.filter(Files::isRegularFile)
                    .sorted(Comparator.comparing(p -> p.getFileName().toString()))
                    .toList();
            // Prefer a plain ASCII name: explorer.exe /select, mangles some shell metacharacters.
            return files.stream()
                    .filter(p -> p.getFileName().toString().matches("[A-Za-z0-9._-]+"))
                    .findFirst()
                    .orElse(files.isEmpty() ? null : files.get(0));
        }
    }

    private static String exchange(Writer in, BufferedReader out, String command) throws Exception {
        in.write(command + "\n");
        in.flush();
        String line = out.readLine();
        if (line == null) {
            throw new IllegalStateException("helper closed");
        }
        return line;
    }

    private static int runPowerShellPerCall(String script, long hwnd) {
        try {
            Process p = new ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive",
                    "-ExecutionPolicy", "Bypass", "-File", script, "-Hwnd", Long.toString(hwnd))
                    .redirectErrorStream(true).start();
            String output = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
            p.waitFor(15, TimeUnit.SECONDS);
            int count = countOf(output);
            if (count < 0) {
                throw new IllegalStateException("parse failed: " + output);
            }
            return count;
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private static int countOf(String json) {
        var m = java.util.regex.Pattern.compile("\"count\"\\s*:\\s*(\\d+)").matcher(json);
        return m.find() ? Integer.parseInt(m.group(1)) : -1;
    }

    private static double internalOf(String json) {
        var m = java.util.regex.Pattern.compile("\"internalMs\"\\s*:\\s*([\\d.]+)").matcher(json);
        return m.find() ? Double.parseDouble(m.group(1)) : -1;
    }

    private static List<Double> measure(int expected, IntSupplier action) {
        List<Double> samples = new ArrayList<>();
        int failures = 0;
        for (int i = 0; i < RUNS; i++) {
            long start = System.nanoTime();
            int count;
            try {
                count = action.getAsInt();
            } catch (Throwable t) {
                failures++;
                continue;
            }
            double ms = (System.nanoTime() - start) / 1_000_000.0;
            if (count != expected) {
                failures++;
            }
            samples.add(ms);
        }
        if (failures > 0) {
            samples.add((double) -failures); // negative marker, removed by emit
        }
        return samples;
    }

    private static void emit(String method, String folder, int expected, int coldCount, double coldMs, List<Double> raw) {
        int failures = 0;
        List<Double> samples = new ArrayList<>();
        for (double d : raw) {
            if (d < 0) {
                failures += (int) -d;
            } else {
                samples.add(d);
            }
        }
        Collections.sort(samples);
        double median = samples.isEmpty() ? -1 : samples.get(samples.size() / 2);
        double p90 = samples.isEmpty() ? -1 : samples.get(Math.min(samples.size() - 1, (int) Math.ceil(samples.size() * 0.9) - 1));
        double min = samples.isEmpty() ? -1 : samples.get(0);
        double max = samples.isEmpty() ? -1 : samples.get(samples.size() - 1);
        System.out.println("{\"method\":\"" + method + "\",\"folder\":\"" + Json.escape(folder)
                + "\",\"expected\":" + expected
                + ",\"coldCount\":" + coldCount + ",\"coldMs\":" + round(coldMs)
                + ",\"runs\":" + samples.size() + ",\"failures\":" + failures
                + ",\"medianMs\":" + round(median) + ",\"p90Ms\":" + round(p90)
                + ",\"minMs\":" + round(min) + ",\"maxMs\":" + round(max)
                + ",\"samples\":[" + join(samples) + "]}");
    }

    private static String join(List<Double> values) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < values.size(); i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(round(values.get(i)));
        }
        return sb.toString();
    }

    private static double round(double v) {
        return Math.round(v * 100.0) / 100.0;
    }
}
