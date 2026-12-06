package spikes.win;

import com.sun.jna.platform.win32.BaseTSD;
import com.sun.jna.platform.win32.WinDef;
import com.sun.jna.platform.win32.WinUser;
import com.sun.jna.platform.win32.WinUser.INPUT;

/**
 * Synthetic keyboard/mouse input used only to set up test selections and to trigger the hotkey.
 * It never reads or records what the user types.
 */
public final class Keys {
    public static final int VK_SHIFT = 0x10;
    public static final int VK_CONTROL = 0x11;
    public static final int VK_MENU = 0x12;
    public static final int VK_ESCAPE = 0x1B;
    public static final int VK_SPACE = 0x20;
    public static final int VK_HOME = 0x24;
    public static final int VK_END = 0x23;
    public static final int VK_LEFT = 0x25;
    public static final int VK_UP = 0x26;
    public static final int VK_RIGHT = 0x27;
    public static final int VK_DOWN = 0x28;
    public static final int VK_RETURN = 0x0D;
    public static final int VK_W = 0x57;
    public static final int VK_A = 0x41;
    public static final int VK_S = 0x53;
    public static final int VK_D = 0x44;

    private static final int MOUSEEVENTF_MOVE = 0x0001;
    private static final int MOUSEEVENTF_LEFTDOWN = 0x0002;
    private static final int MOUSEEVENTF_LEFTUP = 0x0004;
    private static final int MOUSEEVENTF_RIGHTDOWN = 0x0008;
    private static final int MOUSEEVENTF_RIGHTUP = 0x0010;
    private static final int MOUSEEVENTF_MIDDLEDOWN = 0x0020;
    private static final int MOUSEEVENTF_MIDDLEUP = 0x0040;
    private static final int MOUSEEVENTF_ABSOLUTE = 0x8000;
    private static final int MOUSEEVENTF_VIRTUALDESK = 0x4000;

    private Keys() {
    }

    public static void press(int vk) {
        key(vk, false);
        key(vk, true);
    }

    /** Best-effort cleanup so a dropped key-up cannot leave a modifier stuck. */
    public static void releaseModifiers() {
        for (int vk : new int[]{VK_SHIFT, VK_CONTROL, VK_MENU, 0x5B, 0x5C}) {
            key(vk, true);
        }
    }

    public static void chord(int modifier, int vk) {
        key(modifier, false);
        press(vk);
        key(modifier, true);
    }

    /**
     * Sends a whole modifier+key chord in one SendInput call. The smaller the window between
     * "foreground checked" and "keys delivered", the lower the chance of input going elsewhere.
     */
    public static void chordAtomic(int modifier, int vk) {
        INPUT[] inputs = (INPUT[]) new INPUT().toArray(4);
        configure(inputs[0], modifier, false);
        configure(inputs[1], vk, false);
        configure(inputs[2], vk, true);
        configure(inputs[3], modifier, true);
        Win32.U32.SendInput(new WinDef.DWORD(inputs.length), inputs, inputs[0].size());
    }

    public static void key(int vk, boolean up) {
        INPUT input = new INPUT();
        configure(input, vk, up);
        input.write();
        Win32.U32.SendInput(new WinDef.DWORD(1), new INPUT[]{input}, input.size());
    }

    private static void configure(INPUT input, int vk, boolean up) {
        input.type = new WinDef.DWORD(INPUT.INPUT_KEYBOARD);
        input.input.setType(WinUser.KEYBDINPUT.class);
        input.input.ki.wVk = new WinDef.WORD(vk);
        input.input.ki.wScan = new WinDef.WORD(0);
        input.input.ki.dwFlags = new WinDef.DWORD(up ? WinUser.KEYBDINPUT.KEYEVENTF_KEYUP : 0);
        input.input.ki.time = new WinDef.DWORD(0);
        input.input.ki.dwExtraInfo = new BaseTSD.ULONG_PTR(0);
        input.write();
    }

    public static void moveTo(int x, int y) {
        INPUT input = new INPUT();
        input.type = new WinDef.DWORD(INPUT.INPUT_MOUSE);
        input.input.setType(WinUser.MOUSEINPUT.class);
        int vx = 65535;
        int vy = 65535;
        int w = Win32.U32.GetSystemMetrics(78); // SM_CXVIRTUALSCREEN
        int h = Win32.U32.GetSystemMetrics(79); // SM_CYVIRTUALSCREEN
        int ox = Win32.U32.GetSystemMetrics(76); // SM_XVIRTUALSCREEN
        int oy = Win32.U32.GetSystemMetrics(77); // SM_YVIRTUALSCREEN
        input.input.mi.dx = new WinDef.LONG((x - ox) * vx / Math.max(w, 1));
        input.input.mi.dy = new WinDef.LONG((y - oy) * vy / Math.max(h, 1));
        input.input.mi.mouseData = new WinDef.DWORD(0);
        input.input.mi.dwFlags = new WinDef.DWORD(MOUSEEVENTF_MOVE | MOUSEEVENTF_ABSOLUTE | MOUSEEVENTF_VIRTUALDESK);
        input.input.mi.time = new WinDef.DWORD(0);
        input.input.mi.dwExtraInfo = new BaseTSD.ULONG_PTR(0);
        input.write();
        Win32.U32.SendInput(new WinDef.DWORD(1), new INPUT[]{input}, input.size());
    }

    public static void click(int x, int y, boolean right) {
        moveTo(x, y);
        mouseButton(right ? MOUSEEVENTF_RIGHTDOWN : MOUSEEVENTF_LEFTDOWN,
                right ? MOUSEEVENTF_RIGHTUP : MOUSEEVENTF_LEFTUP);
    }

    public static void middleClick() {
        mouseButton(MOUSEEVENTF_MIDDLEDOWN, MOUSEEVENTF_MIDDLEUP);
    }

    private static void mouseButton(int down, int up) {
        INPUT input = new INPUT();
        input.type = new WinDef.DWORD(INPUT.INPUT_MOUSE);
        input.input.setType(WinUser.MOUSEINPUT.class);
        input.input.mi.dx = new WinDef.LONG(0);
        input.input.mi.dy = new WinDef.LONG(0);
        input.input.mi.mouseData = new WinDef.DWORD(0);
        input.input.mi.dwFlags = new WinDef.DWORD(down);
        input.input.mi.time = new WinDef.DWORD(0);
        input.input.mi.dwExtraInfo = new BaseTSD.ULONG_PTR(0);
        input.write();
        Win32.U32.SendInput(new WinDef.DWORD(1), new INPUT[]{input}, input.size());
        input.input.mi.dwFlags = new WinDef.DWORD(up);
        input.write();
        Win32.U32.SendInput(new WinDef.DWORD(1), new INPUT[]{input}, input.size());
    }
}
