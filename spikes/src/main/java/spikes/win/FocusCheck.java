package spikes.win;

/** Quick check that this background process can move foreground to an Explorer test window. */
public final class FocusCheck {
    public static void main(String[] args) {
        var original = Win32.foreground();
        System.out.println("original=" + Win32.handle(original) + " " + Win32.className(original)
                + " '" + Win32.title(original) + "'");
        var target = ExplorerControl.findByPath("C:\\dev\\spike-testdata\\ten");
        if (target == null) {
            System.out.println("ten window not found");
            return;
        }
        var hwnd = Win32.hwnd(target.hwnd());
        boolean ok = ExplorerControl.focus(hwnd);
        var fg = Win32.foreground();
        System.out.println("focus=" + ok + " fg=" + Win32.handle(fg) + " " + Win32.className(fg)
                + " '" + Win32.title(fg) + "'");
        ExplorerControl.sleep(400);
        boolean back = ExplorerControl.focus(original);
        System.out.println("restored=" + back + " fg=" + Win32.className(Win32.foreground())
                + " '" + Win32.title(Win32.foreground()) + "'");
    }
}
