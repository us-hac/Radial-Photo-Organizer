package spikes.shell;

import spikes.win.Win32;

import java.util.List;

/** Ad-hoc probe: list Explorer windows and the foreground window's selection. */
public final class Probe {
    public static void main(String[] args) {
        long foreground = Win32.handle(Win32.foreground());
        System.out.println("foreground hwnd=" + foreground + " class=" + Win32.className(Win32.foreground())
                + " title=" + Win32.title(Win32.foreground()));

        long started = System.nanoTime();
        ShellSelection shell = new ShellSelection();
        try {
            List<ShellSelection.WindowInfo> windows = shell.windows();
            long elapsed = (System.nanoTime() - started) / 1_000_000;
            System.out.println("windows=" + windows.size() + " firstCallMs=" + elapsed);
            for (ShellSelection.WindowInfo w : windows) {
                System.out.printf("  hwnd=%d loc=%s name=%s selected=%d err=%s%n",
                        w.hwnd(), w.locationUrl(), w.locationName(), w.selectedCount(), w.error());
            }
            List<ShellSelection.SelectedItem> selected = shell.selectionFor(foreground);
            System.out.println("foreground selection=" + selected.size());
            for (ShellSelection.SelectedItem item : selected) {
                System.out.println("  " + item.path() + " folder=" + item.folder());
            }
        } finally {
            shell.close();
        }
    }
}
