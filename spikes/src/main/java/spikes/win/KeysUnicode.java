package spikes.win;

import com.sun.jna.platform.win32.BaseTSD;
import com.sun.jna.platform.win32.WinDef;
import com.sun.jna.platform.win32.WinUser;
import com.sun.jna.platform.win32.WinUser.INPUT;

/** Unicode text injection for test-only address bar / search box setup. */
public final class KeysUnicode {
    private KeysUnicode() {
    }

    public static void type(char c) {
        send(c, false);
        send(c, true);
    }

    private static void send(char c, boolean up) {
        INPUT input = new INPUT();
        input.type = new WinDef.DWORD(INPUT.INPUT_KEYBOARD);
        input.input.setType(WinUser.KEYBDINPUT.class);
        input.input.ki.wVk = new WinDef.WORD(0);
        input.input.ki.wScan = new WinDef.WORD(c);
        input.input.ki.dwFlags = new WinDef.DWORD(WinUser.KEYBDINPUT.KEYEVENTF_UNICODE
                | (up ? WinUser.KEYBDINPUT.KEYEVENTF_KEYUP : 0));
        input.input.ki.time = new WinDef.DWORD(0);
        input.input.ki.dwExtraInfo = new BaseTSD.ULONG_PTR(0);
        input.write();
        Win32.U32.SendInput(new WinDef.DWORD(1), new INPUT[]{input}, input.size());
    }
}
