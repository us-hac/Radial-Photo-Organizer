package spikes.shell;

import spikes.win.ExplorerControl;
import spikes.win.Win32;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;

public final class HelperCheck {
    public static void main(String[] args) throws Exception {
        var original = Win32.foreground();
        try {
            var target = ExplorerControl.findByPath("C:\\dev\\spike-testdata\\images");
            if (target == null) {
                System.out.println("images window not found");
                return;
            }
            System.out.println("focus=" + ExplorerControl.focus(Win32.hwnd(target.hwnd())));
            String javaExe = java.nio.file.Path.of(System.getProperty("java.home"), "bin", "java.exe").toString();
            Process p = new ProcessBuilder(javaExe, "--enable-native-access=ALL-UNNAMED",
                    "-cp", System.getProperty("java.class.path"), "spikes.shell.SelectionHelperServer").start();
            BufferedReader out = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8));
            Writer in = new OutputStreamWriter(p.getOutputStream(), StandardCharsets.UTF_8);
            for (int i = 0; i < 5; i++) {
                in.write("select\n");
                in.flush();
                String line = out.readLine();
                System.out.println("run " + i + ": " + line);
            }
            in.write("quit\n");
            in.flush();
            p.waitFor();
            System.out.println("exit=" + p.exitValue());
        } finally {
            ExplorerControl.focus(original);
        }
    }
}
