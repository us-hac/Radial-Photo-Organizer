package spikes.shell;

import com.sun.jna.Pointer;
import com.sun.jna.platform.win32.COM.util.Factory;
import com.sun.jna.platform.win32.COM.util.IDispatch;
import com.sun.jna.platform.win32.COM.util.annotation.ComObject;
import com.sun.jna.platform.win32.COM.util.annotation.ComProperty;
import com.sun.jna.platform.win32.WinDef.HWND;
import spikes.win.Win32;

import java.util.ArrayList;
import java.util.List;

/**
 * Shell COM automation through jna-platform's late-bound IDispatch proxy.
 * Read-only: only enumerates Explorer windows and reads their selection.
 */
public final class ShellSelection implements AutoCloseable {
    @ComObject(progId = "Shell.Application")
    public interface IShellDispatch extends IDispatch {
        @ComProperty(name = "Windows")
        IDispatch getWindows();
    }

    public record WindowInfo(long hwnd, String locationUrl, String locationName,
                             int selectedCount, String error) {
    }

    public record SelectedItem(String path, String name, boolean folder) {
    }

    public record SelectionResult(long hwnd, String activeTab, List<SelectedItem> items,
                                  int candidateTabs, String error) {
    }

    private final Factory factory;
    private final IShellDispatch shell;

    public ShellSelection() {
        factory = new Factory();
        shell = factory.createObject(IShellDispatch.class);
    }

    @Override
    public void close() {
        try {
            factory.disposeAll();
        } catch (Throwable ignored) {
            // Spike: best effort.
        }
    }

    public List<WindowInfo> windows() {
        List<WindowInfo> result = new ArrayList<>();
        IDispatch windows = shell.getWindows();
        int count = intProp(windows, "Count");
        for (int i = 0; i < count; i++) {
            IDispatch window = item(windows, i);
            if (window == null) {
                continue;
            }
            long hwnd = longProp(window, "HWND");
            String url = "";
            String name = "";
            int selected = -1;
            String error = null;
            try {
                url = strProp(window, "LocationURL");
                name = strProp(window, "LocationName");
                IDispatch document = prop(window, "Document");
                IDispatch items = invoke(document, "SelectedItems");
                selected = intProp(items, "Count");
            } catch (Throwable t) {
                error = t.getClass().getSimpleName() + ": " + shortMessage(t);
            }
            result.add(new WindowInfo(hwnd, url, name, selected, error));
        }
        return result;
    }

    /** Selection for the window with this HWND, disambiguating multiple tabs by active-tab name. */
    public List<SelectedItem> selectionFor(long hwnd) {
        return selectionForActive(hwnd).items();
    }

    public SelectionResult selectionForActive(long hwnd) {
        return selectionForActive(hwnd, true);
    }

    /**
     * @param details when false, only Path is fetched; Name and IsFolder are skipped, which is
     *                roughly one third of the per-item cross-process calls.
     */
    public SelectionResult selectionForActive(long hwnd, boolean details) {
        String activeTab = activeTabName(Win32.hwnd(hwnd));
        List<IDispatch> candidates = new ArrayList<>();
        List<String> locations = new ArrayList<>();
        IDispatch windows = shell.getWindows();
        int count = intProp(windows, "Count");
        for (int i = 0; i < count; i++) {
            IDispatch window = item(windows, i);
            if (window != null && longProp(window, "HWND") == hwnd) {
                candidates.add(window);
                try {
                    locations.add(strProp(window, "LocationURL"));
                } catch (Throwable t) {
                    locations.add("");
                }
            }
        }
        if (candidates.isEmpty()) {
            return new SelectionResult(hwnd, activeTab, List.of(), 0, "no ShellWindow with this HWND");
        }
        IDispatch chosen = candidates.get(0);
        String error = null;
        if (candidates.size() > 1) {
            int match = -1;
            for (int i = 0; i < candidates.size(); i++) {
                String name = "";
                try {
                    name = strProp(candidates.get(i), "LocationName");
                } catch (Throwable ignored) {
                    // Try URL segment below.
                }
                if (name.equals(activeTab) || urlLastSegment(locations.get(i)).equals(activeTab)) {
                    if (match >= 0) {
                        match = -2; // ambiguous
                        break;
                    }
                    match = i;
                }
            }
            if (match >= 0) {
                chosen = candidates.get(match);
            } else if (match == -2) {
                error = "ambiguous active tab: duplicate display name '" + activeTab + "'";
            } else {
                error = "could not match active tab '" + activeTab + "'";
            }
        }

        List<SelectedItem> result = new ArrayList<>();
        try {
            IDispatch document = prop(chosen, "Document");
            IDispatch items = invoke(document, "SelectedItems");
            int n = intProp(items, "Count");
            for (int j = 0; j < n; j++) {
                IDispatch item = item(items, j);
                if (item == null) {
                    continue;
                }
                String path = strProp(item, "Path");
                String name = "";
                boolean folder = false;
                if (details) {
                    name = strProp(item, "Name");
                    try {
                        folder = boolProp(item, "IsFolder");
                    } catch (Throwable t) {
                        folder = false;
                    }
                }
                result.add(new SelectedItem(path, name, folder));
            }
        } catch (Throwable t) {
            error = t.getClass().getSimpleName() + ": " + shortMessage(t);
        }
        return new SelectionResult(hwnd, activeTab, result, candidates.size(), error);
    }

    /** Text of the first (topmost / active) ShellTabWindowClass child. */
    public static String activeTabName(HWND hwnd) {
        if (hwnd == null) {
            return "";
        }
        String[] found = {""};
        Win32.U32.EnumChildWindows(hwnd, (child, data) -> {
            if (found[0].isEmpty() && "ShellTabWindowClass".equals(Win32.className(child))) {
                found[0] = Win32.title(child);
            }
            return true;
        }, Pointer.NULL);
        if (!found[0].isEmpty()) {
            return found[0];
        }
        String title = Win32.title(hwnd);
        int dash = title.lastIndexOf(" - ");
        return dash > 0 ? title.substring(0, dash) : title;
    }

    private static String urlLastSegment(String url) {
        if (url == null || url.isEmpty()) {
            return "";
        }
        String s = url.replace('/', '\\');
        int cut = s.lastIndexOf('\\');
        String last = cut >= 0 ? s.substring(cut + 1) : s;
        try {
            return spikes.win.ExplorerControl.decodeUrl(last);
        } catch (Throwable t) {
            return last;
        }
    }

    private static IDispatch item(IDispatch collection, int index) {
        return collection.invokeMethod(IDispatch.class, "Item", index);
    }

    private static IDispatch prop(IDispatch d, String name) {
        return d.getProperty(IDispatch.class, name);
    }

    private static IDispatch invoke(IDispatch d, String name, Object... args) {
        return d.invokeMethod(IDispatch.class, name, args);
    }

    private static int intProp(IDispatch d, String name) {
        Number n = d.getProperty(Number.class, name);
        return n == null ? -1 : n.intValue();
    }

    private static long longProp(IDispatch d, String name) {
        Number n = d.getProperty(Number.class, name);
        return n == null ? 0 : n.longValue();
    }

    private static String strProp(IDispatch d, String name) {
        Object v = d.getProperty(String.class, name);
        return v == null ? "" : v.toString();
    }

    private static boolean boolProp(IDispatch d, String name) {
        Object v = d.getProperty(Boolean.class, name);
        return Boolean.TRUE.equals(v);
    }

    private static String shortMessage(Throwable t) {
        String m = t.getMessage();
        if (m == null) {
            return "";
        }
        int nl = m.indexOf('\n');
        return nl > 0 ? m.substring(0, nl) : m;
    }
}
