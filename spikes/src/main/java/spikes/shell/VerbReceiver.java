package spikes.shell;

import com.sun.jna.platform.win32.Kernel32;
import com.sun.jna.platform.win32.WinBase;
import com.sun.jna.platform.win32.WinNT;
import com.sun.jna.ptr.IntByReference;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Long-running receiver for the registry-verb / Send-To prototype. The tiny C# launcher forwards
 * its argv to this named pipe, so a single app instance can receive selections from Explorer.
 *
 * <p>Pipe is created with FILE_FLAG_FIRST_PIPE_INSTANCE, so a second receiver fails instead of
 * silently sharing the name.</p>
 */
public final class VerbReceiver {
    private static final String PIPE = "\\\\.\\pipe\\radial-spike-verb";
    private static final int PIPE_ACCESS_INBOUND = 0x00000001;
    private static final int PIPE_TYPE_BYTE = 0x00000000;
    private static final int PIPE_READMODE_BYTE = 0x00000000;
    private static final int PIPE_WAIT = 0x00000000;
    private static final int FILE_FLAG_FIRST_PIPE_INSTANCE = 0x00080000;
    private static final int ERROR_PIPE_CONNECTED = 535;

    public static void main(String[] args) {
        long runMs = 120_000;
        for (String a : args) {
            if (a.startsWith("--run-ms=")) {
                runMs = Long.parseLong(a.substring("--run-ms=".length()));
            }
        }
        WinNT.HANDLE pipe = Kernel32.INSTANCE.CreateNamedPipe(PIPE,
                PIPE_ACCESS_INBOUND | FILE_FLAG_FIRST_PIPE_INSTANCE,
                PIPE_TYPE_BYTE | PIPE_READMODE_BYTE | PIPE_WAIT,
                1, 64 * 1024, 64 * 1024, 0, null);
        if (pipe == null || WinNT.INVALID_HANDLE_VALUE.equals(pipe)) {
            System.out.println("{\"pipe\":\"unavailable\",\"error\":" + Kernel32.INSTANCE.GetLastError() + "}");
            return;
        }
        System.out.println("{\"pipe\":\"listening\",\"name\":\"radial-spike-verb\"}");

        long deadline = System.currentTimeMillis() + runMs;
        Thread watcher = new Thread(() -> {
            while (System.currentTimeMillis() < deadline) {
                try {
                    Thread.sleep(500);
                } catch (InterruptedException e) {
                    return;
                }
            }
            Kernel32.INSTANCE.CloseHandle(pipe);
        }, "pipe-deadline");
        watcher.setDaemon(true);
        watcher.start();

        try {
            while (System.currentTimeMillis() < deadline) {
                boolean connected = Kernel32.INSTANCE.ConnectNamedPipe(pipe, null);
                if (!connected && Kernel32.INSTANCE.GetLastError() != ERROR_PIPE_CONNECTED) {
                    System.out.println("{\"pipe\":\"connect-failed\",\"error\":"
                            + Kernel32.INSTANCE.GetLastError() + "}");
                    break;
                }
                String payload = readAll(pipe);
                if (payload != null) {
                    emit(payload);
                }
                Kernel32.INSTANCE.DisconnectNamedPipe(pipe);
            }
        } finally {
            Kernel32.INSTANCE.CloseHandle(pipe);
        }
    }

    private static String readAll(WinNT.HANDLE pipe) {
        StringBuilder text = new StringBuilder();
        byte[] buffer = new byte[8192];
        IntByReference read = new IntByReference();
        while (true) {
            boolean ok = Kernel32.INSTANCE.ReadFile(pipe, buffer, buffer.length, read, null);
            if (!ok || read.getValue() <= 0) {
                int error = Kernel32.INSTANCE.GetLastError();
                if (error == 109 || error == 0) { // ERROR_BROKEN_PIPE
                    break;
                }
                System.out.println("{\"pipe\":\"read-failed\",\"error\":" + error + "}");
                break;
            }
            text.append(new String(buffer, 0, read.getValue(), StandardCharsets.UTF_8));
            if (text.length() > 4 * 1024 * 1024) {
                break;
            }
        }
        return text.length() == 0 ? null : text.toString();
    }

    private static void emit(String payload) {
        String[] lines = payload.split("\\r?\\n", -1);
        if (lines.length < 3) {
            System.out.println("{\"pipe\":\"malformed\",\"bytes\":" + payload.length() + "}");
            return;
        }
        long processStart;
        long mainStart;
        int count;
        try {
            processStart = Long.parseLong(lines[0].trim());
            mainStart = Long.parseLong(lines[1].trim());
            count = Integer.parseInt(lines[2].trim());
        } catch (NumberFormatException e) {
            System.out.println("{\"pipe\":\"bad-header\",\"first\":\"" + Json.escape(lines[0]) + "\"}");
            return;
        }
        List<String> argv = new ArrayList<>();
        for (int i = 0; i < count && 3 + i < lines.length; i++) {
            argv.add(lines[3 + i]);
        }
        long now = System.currentTimeMillis();
        double epochOffsetMs = 62_135_596_800_000.0; // .NET ticks (0001-01-01) -> Unix epoch ms
        double fromProcessMs = now - (processStart / 10_000.0 - epochOffsetMs);
        double fromMainMs = now - (mainStart / 10_000.0 - epochOffsetMs);
        long existing = argv.stream().filter(a -> {
            try {
                return java.nio.file.Files.exists(java.nio.file.Path.of(a));
            } catch (Throwable t) {
                return false;
            }
        }).count();
        StringBuilder json = new StringBuilder("{\"verb\":\"received\",\"count\":").append(argv.size())
                .append(",\"existing\":").append(existing)
                .append(",\"fromProcessStartMs\":").append(round(fromProcessMs))
                .append(",\"fromMainMs\":").append(round(fromMainMs))
                .append(",\"argv\":[");
        for (int i = 0; i < argv.size(); i++) {
            if (i > 0) {
                json.append(',');
            }
            json.append('"').append(Json.escape(argv.get(i))).append('"');
        }
        json.append("]}");
        System.out.println(json);
    }

    private static double round(double v) {
        return Math.round(v * 100.0) / 100.0;
    }
}
