# Milestone 4 — Decisions (from spike results)

Status: **4A complete for the automated spikes; hands-on checks still open.** Only spikes with saved
output are treated as evidence. Everything under `spikes/` is throwaway research code and is not part
of the application build.

Evidence lives in `spikes/results/*.jsonl`. Some files are UTF-16LE with a BOM (`tray-*`, `hotkey`,
`mouse`, `overlay`, `search`, `scenarios*`, `bench-*`, `hookkeys*`); read them with
`Get-Content -Encoding Unicode`. The `sendto*` files are UTF-8.

Environment: Windows 11, one 1920x1080 display at **125%** scaling, JDK 25.0.4.1.

---

## 1. Final recommendation

| Area | Recommended path | Fallbacks, in order |
|------|------------------|---------------------|
| **A. Getting the selection** | In-process Shell COM read of the active Explorer tab, asynchronous and cached; on any error return "no selection" | 1) Per-user **Send To** shortcut → launcher → named pipe; 2) legacy context-menu verb (optional, secondary); 3) clipboard `CF_HDROP`, explicit user action only, last resort |
| **B. Activation** | `RegisterHotKey` via JNA on a dedicated message-loop thread, rebindable, handle error 1409 | 1) A second user-chosen chord; 2) optional `Ctrl`+middle-click trigger; 3) JNativeHook only if a non-consuming hook is required |
| **C. Menu hosting** | Transparent, undecorated, always-on-top JavaFX stage over the target screen; take focus (`direct`, `attach` only if needed); return focus on close | 1) `WH_KEYBOARD_LL` no-focus model while the menu is open; 2) docked/normal window as a degraded mode |

The rest of this document records the evidence and the caveats behind that recommendation.

---

## 2. A1 — Reading the Explorer selection (Shell COM)

**Decision: use Shell COM through jna-platform's `IDispatch` proxy, in-process, read-only.**

Measurements (median ms, 20 runs, zero failures unless noted):

| Method | 1 file | 10 files | 315 files |
|--------|-------:|---------:|----------:|
| JNA in-process | 31.74 | 66.70 | 821.17 |
| JNA paths only (`details=false`) | 23.61 | 36.50 | 460.23 |
| PowerShell, new process per call | ~1096 | ~1087 | ~1533 |
| One long-running PowerShell helper | 12.00 | 23.49 | 414.18 |
| One long-running JNA helper process | 43.01 | 73.47 | 806.55 |

In-process JNA is the only variant that is both fast and correct at every size. The 315-item read
takes ~0.5-0.8 s, so the UI must not block on it: read asynchronously and cache the result.

### 2.1 Final A1 matrix

| Case | Expected | Observed | Verdict | Evidence |
|------|----------|----------|---------|----------|
| Single file, `ten` | 1 | 1 | **Pass** | `bench-ten-single` (JNA only) |
| 10 files, `ten` | 10 | 10 | **Pass** | `bench-10` |
| 315 files, `images` | 315 | 315 | **Pass** | `bench-315` |
| Cold start, 1 file | 1 | 1 | **Pass** | `bench-01` |
| Two separate Explorer windows | 315 / 10 | 315 / 10 | **Pass** | `scenarios` |
| Mixed files and folders | 30 | 30 (1 folder, 0 PNG) | **Pass** | `scenarios` |
| Spaces + unicode, 315 items | 315 distinct, 0 missing | 315 distinct, 0 missing | **Pass** | `scenarios` |
| No selection | 0 | 0 | **Pass** | `scenarios` |
| Unicode folder `café crème` | **5** (test said 6) | 5 | **Pass after fixing the expectation** | folder listing + `scenarios2` |
| Spaces folder | 6 | 6 | **Pass** | `scenarios2` |
| Long item name | 1 | 1 | **Pass** | `scenarios2` |
| Second volume `Y:\pictures` | 2 | 2 | **Pass** | `scenarios` |
| This PC / Libraries / Desktop / OneDrive Pictures | 0, readable | 0, no error | **Pass** | `scenarios` |
| Quick Access CLSID namespace | 0, readable | 0, no error | **Pass** | `scenarios2` |
| Path > 260 characters | at least 1 | Explorer did not open it | **Untested / likely real limitation** | `scenarios` |
| `shell:Home` | window opens | could not open | **Test/launcher issue** | `scenarios` |
| Search results via harness | window opens | no window appeared | **Test/launcher/timing issue** | `scenarios`, `scenarios2` |
| Search results opened manually | readable | 358 items, no error | **Pass** | `search.jsonl` |
| Several tabs in one window | active tab only | no saved output | **Unverified** | — |

### 2.2 Windows 11 tabs: what is known and what is not

**There is no saved tab result.** `TabProbe`, `TabProbe2`, `TabProbe3`, `TabOrderProbe` and
`TabSelectionCheck` print to stdout; none of their output was redirected into `spikes/results/`.
They may have been run interactively, but that cannot be claimed as evidence. This is **unverified**.

How the implementation is meant to work:

1. `Shell.Application.Windows()` is assumed to expose one `ShellWindow` per tab, with the same
   top-level `HWND` for tabs in one window.
2. The active tab is identified by walking the window's children and taking the text of the first
   `ShellTabWindowClass` (`ShellSelection.activeTabName`). If there is no such child, it falls back
   to the window title before ` - `.
3. `selectionForActive(hwnd)` collects every `ShellWindow` whose `HWND` matches, then matches each
   candidate's `LocationName` (or URL last segment) against that active-tab text. Exactly one match
   wins; duplicate names or no match produce an error.

Reliability is bounded by three unverified assumptions: Shell.Application really lists every tab,
the first `ShellTabWindowClass` in enum order really is the active tab, and tab display names are
unique. Duplicate folder names are ambiguous by design. Production code must treat `error != null`
as "do not act", not as a readable selection (some spike probes were looser).

**Manual checklist (needs your hands; a guarded `TabProbe` variant is a 4B task):**

1. Open one Explorer window and create three tabs (`Ctrl+T`), navigating them to
   `spike-testdata\ten`, `spike-testdata\mixed`, and `spike-testdata\images`.
2. Select a different number of items in each tab (for example 1, 10, 315).
3. Make `mixed` the active tab and run the probe; report `activeTab`, `candidates`, `count`, `error`.
4. Switch to `ten`, run again; switch to `images`, run again. Report the same four values.
5. Open a second tab to the **same folder** as another tab and repeat; report whether it returns an
   ambiguity error instead of guessing.

### 2.3 Why `bench-ten-single` shows 0 items for the helper transports

That file is **stale**, not a current bug:

- It lacks the `jna-paths-only` line that the current `SelectionBench` always emits, so an earlier
  version of the harness produced it.
- That earlier version asked the PowerShell per-call, PowerShell helper and JNA helper to read the
  selection **without passing the target HWND**. The helpers fell back to the foreground window. The
  harness had already returned focus to the original window (Chrome), so all three read Chrome and
  returned 0.
- In-process JNA always passed the HWND, so it kept working, which matches the file.

The current code passes `target.hwnd()` to every transport (`-Hwnd` for the PowerShell script,
`select <hwnd>` for the helpers). The later `bench-01`, `bench-10` and `bench-315` runs show
0 failures and correct counts, which confirms the fix. A regression comment was added in
`SelectionBench.java`; no behavioural change was needed.

### 2.4 Classification of the failing scenarios

- **Unicode folder — test expectation error, not a COM failure.** The folder contains `memo.txt`
  plus four PNGs, i.e. **5 files**, while `scenarios2` expected 6. It read 5 of 5 correctly. The
  earlier "could not open folder" was a launcher/timing problem that disappeared on rerun.
- **Spaces folder — test/timing problem.** The first run could not open the window; the rerun read
  6 of 6.
- **Over-260-character path — likely a real limitation, unproven.** Explorer did not open the path
  from the harness, so the selection read was never exercised. Needs a long-path-enabled machine
  and a manual check.
- **`shell:Home` — test/launcher problem.** The URI did not open; the Quick Access CLSID namespace
  did open and was readable with 0 items. Use the CLSID, not `shell:Home`.
- **`search-ms` — test/launcher/timing problem, not a COM read failure.** The harness could not make
  the search window appear reliably, but a manually opened search view was read successfully
  (`search.jsonl`, 358 items). Needs a manual confirmation in the real UI.

---

## 3. A2 — Send To / explicit "send to organizer" path

**Decision: use a per-user Send To shortcut as the explicit secondary path. The registry verb is
retired for now; do not spend more time on it in 4A.**

What was built and run:

- `tools/register-sendto.ps1` creates
  `%APPDATA%\Microsoft\Windows\SendTo\Radial Photo Organizer (spike).lnk`, targeting
  `native/VerbLauncher.exe`.
- `tools/unregister-sendto.ps1` removes only that shortcut.
- `VerbLauncher.exe` forwards its whole argv (one path per argument) over the
  `radial-spike-verb` named pipe to `VerbReceiver`.
- Two launches of `VerbLauncher.exe` with **10 paths each** produced **two connections with
  `count=10`** in `sendto.jsonl`; the second launch included 6 paths with spaces and 4 with
  `café crème`, and `count=10`, `existing=10`.
- Unicode is preserved end to end. The first test looked broken because the receiver wrote its
  stdout in the console code page; re-running with `-Dstdout.encoding=UTF-8` gave
  `unicodePath=true` (`sendto-unicode-summary.jsonl`, `sendto-summary.jsonl`).
- The timing bug is fixed in `VerbReceiver.java` (the old epoch conversion was wrong). New values
  are sane: **138.16 ms / 116.46 ms** process-to-receive and **19.33 ms / 16.84 ms**
  main-to-receive. The old `verb-receiver-single.jsonl` still contains the broken ~`-6.2e13`
  values; it was recorded before the fix and is left as historical evidence.
- The shortcut was removed after the test; `Test-Path` reports **False**.

**What was NOT tested:** the actual Explorer Send To UI on a multi-selection. The automated attempt
failed because this build's `Shell.Application` `FolderItems` object does not expose `InvokeVerb`
to PowerShell/VBScript (error 438), so there is no saved proof that Explorer passes all 10 selected
files to the shortcut in **one** process. The launcher/pipe half is proven; the Explorer half needs
your hands.

### 3.1 Where Send To and the old verb appear on Windows 11

- **Send To** is **not** in the Windows 11 compact (new) context menu. It is in the legacy menu:
  right-click → **Show more options** (or `Shift+F10`), then **Send to**.
- The old registry verb (`HKCU\Software\Classes\*\shell\RadialSpike`) is also a legacy-menu entry.
  Windows 11's new menu only shows `IExplorerCommand`-based or packaged entries; a plain registry
  verb appears under **Show more options**, if at all. The spike never got a visual confirmation:
  the Win32 popup enumeration saw 0 XAML menu windows (`verb-menu-probe.jsonl`). The verb has now
  been removed.
- Practical consequence: Send To costs one extra click or `Shift+F10` on Windows 11. That is
  acceptable for a secondary path, not for the primary trigger.

### 3.2 Multi-select risk

Explorer may call the Send To target **once with all paths** or **once per file**. The spike
receiver can already handle both, but the app must debounce/merge bursts: if N launches arrive
within a short window, treat them as one selection. Until the hands-on test below is done, assume
one-process-per-file is possible.

### 3.3 Manual checklist (needs your hands)

1. Re-create the shortcut:
   `powershell -ExecutionPolicy Bypass -File spikes\tools\register-sendto.ps1`.
2. Start the receiver from `spikes/`:
   `java -Dstdout.encoding=UTF-8 --enable-native-access=ALL-UNNAMED -cp "target\classes;$(Get-Content target\cp.txt -Raw)" spikes.shell.VerbReceiver --run-ms=120000`.
3. Open `spike-testdata\ten` in Explorer, select all **10** files, right-click →
   **Show more options** → **Send to** → **Radial Photo Organizer (spike)**.
4. Report: how many `received` lines, the `count` on each, and whether all 10 paths are present.
5. Repeat in **search results**: search `spike-testdata` for `ten-`, select 10 results, Send To.
   Report the `count` and whether the paths are real files (not virtual search URLs).
6. Repeat in **Home**: open Home, select anything it allows, Send To. Report whether the menu item
   is available and what arrives.
7. Clean up: `powershell -ExecutionPolicy Bypass -File spikes\tools\unregister-sendto.ps1` and
   confirm the `.lnk` is gone.

Expected: one launch with 10 paths. If you see 10 launches with 1 path each, note it; the app will
need burst merging.

---

## 4. A3 — Clipboard fallback (analysis only, **NOT TESTED**)

**Decision: do not build the clipboard prototype in 4A. Keep it as a documented last resort.**

It is the worst of the three options because:

- **It destroys the user's clipboard.** Reading `CF_HDROP` is harmless, but producing it requires a
  synthetic `Ctrl+C` in Explorer, which overwrites whatever the user had copied. Restoring the old
  clipboard is unreliable across formats, delayed rendering, and owner-process lifetime.
- **It needs focus and timing.** A synthetic `Ctrl+C` only works if the target Explorer window is
  foreground and the selection is settled. The app then has to wait for `CF_HDROP` to appear, with
  no completion signal beyond polling `IsClipboardFormatAvailable`. Slow copies (315 files, network
  paths, OneDrive placeholders) make this racy.
- **It changes semantics.** Explorer may put a "copy" or "cut" (`Preferred DropEffect`) marker on
  the data; treating it as copy when the user pressed cut would be wrong. Search results and some
  virtual folders may not produce file-system paths at all.
- **It is privacy-sensitive.** The clipboard can contain passwords or personal data from other apps.
  The app must read only `CF_HDROP`, only on an explicit user action, never log it, and never keep
  it. Clipboard history/cloud sync may already have copied the file list elsewhere.
- **It can fail or block.** Another app can hold the clipboard open; the app must retry with a
  timeout. Reading the clipboard of an elevated process from a medium-integrity app is not
  supported.

If it is ever built, make it an explicit command ("Use clipboard selection"), never automatic, and
show the file count before acting.

---

## 5. B1 — Global shortcut

**Decision: `RegisterHotKey` (JNA) on a dedicated message-loop thread, with a user-rebindable chord.**

Evidence (`hotkey.jsonl`):

- Registration succeeds; a duplicate registration fails cleanly with `GetLastError=1409`
  (`ERROR_HOTKEY_ALREADY_REGISTERED`), which gives a clear "already in use" signal.
- 20/20 activations, median 0.0 ms (tick resolution), and the focused app saw **0** `F9`: the chord
  is consumed.
- JNativeHook also works (20/20, 2.0 ms median, 60 events for 20 chords) but does **not** consume
  the chord; the focused app still received `F10`. That is only useful for the no-focus model.

Caveats:

- `RegisterHotKey` needs a message loop on the registering thread. Keep that thread alive for the
  life of the app and unregister on exit.
- If the chord is taken, offer a rebind. Do not silently fall back to a hook.
- The probe used synthetic input (see §9); real-hardware behavior needs the hands-on test.

## 5.1 B2 — Mouse trigger

**Decision: technically feasible, optional and off by default.**

`mouse.jsonl`: `Ctrl` + middle click is visible to `WH_MOUSE_LL`, with modifier state; returning 1
suppresses delivery to the foreground app; pointer and focus restore cleanly. Not tested: real
Explorer middle-click actions, drag thresholds, vendor mouse drivers, and accidental triggers.

---

## 6. C1 — Overlay placement and display scaling

**Decision: full-screen transparent topmost stage, centre clamped so the whole 260 px ring stays
on-screen.**

Measured on this machine (`display.jsonl`):

| Property | Value |
|----------|-------|
| Windows scaling (AppliedDPI) | **120 = 125%** |
| Physical panel | 1920x1080 |
| JavaFX logical screen | **1536x864** |
| JavaFX `outputScale` | **1.25** |
| Raw Win32 cursor (DPI-aware JavaFX process) | (1278, 425) |
| `cursor / 1.25` | (1022.4, 340.0) |

The DPI-unaware PowerShell host independently reported the cursor at (1022, 340), and the screen as
1536x864. So the conversion used by the overlay (`GetCursorPos` physical / `getOutputScaleX()`)
matches JavaFX's logical coordinates at 125%. The stage is positioned at the visual-bounds origin
(0,0 on this single monitor), and the menu centre lands on the pointer.

Edge behavior: `RadialGeometry.clampCenter` clamps the centre to
`[130, width-130] x [130, height-130]`, so the 260 px menu is fully visible. At the four corners the
centre is shifted **up to 130 px away from the pointer**:

| Corner | Pointer | Clamped centre | Menu rect | Inside |
|--------|---------|----------------|-----------|--------|
| top-left | (0, 0) | (130, 130) | [0,0,260,260] | yes |
| top-right | (1535, 0) | (1406, 130) | [1276,0,1536,260] | yes |
| bottom-left | (0, 863) | (130, 734) | [0,604,260,864] | yes |
| bottom-right | (1535, 863) | (1406, 734) | [1276,604,1536,864] | yes |

That is the correct trade-off: near an edge the ring is not centred exactly on the pointer, but it
is never clipped. The pointer stays inside the dead zone/inner ring, so hit testing still works.

**Elevated (admin) Explorer window:** **not tested, and deliberately not worked around.** The spike
runs at medium integrity. A medium-integrity process is expected to fail or get an empty/error
result when reading an elevated Explorer via Shell COM, and UIPI is expected to block focus/message
interaction. The app should detect "elevated / inaccessible" and tell the user to run both at the
same integrity or use Send To; it must not attempt UIPI bypasses.

**Manual checklist (other scales or a second monitor):**

1. On the same machine, set scaling to 100%, 150% and 175% (sign out/in if Windows asks).
2. Run the overlay with the pointer at the screen centre; record whether the ring centre is under
   the pointer and whether the ring is the same visual size.
3. Put the pointer in each corner; record whether the ring stays fully visible and whether the
   centre shift looks acceptable.
4. Attach a second monitor. Set it to a **different** scale (for example primary 125%, second 100%).
5. Move the pointer to the second monitor, open the overlay, and record: which screen it appears on,
   whether it is centred, and whether the ring is clipped or the wrong size.
6. Repeat with the second monitor to the left (negative coordinates). The current spike assumes the
   primary screen and primary scale; this is expected to fail and is a 4B fix.

---

## 7. C2 / C3 — Input and focus return

**Decision: prefer taking focus with the transparent stage (`direct`, then `attach` only if
needed); keep the no-focus `WH_KEYBOARD_LL` model as a fallback.**

Evidence (`overlay.jsonl`, synthetic input):

- `direct` (show + `requestFocus`): 20/20 focused, 20/20 chosen, median hotkey→focus 39.0 ms,
  show→focus 35.42 ms.
- `attach` (`AttachThreadInput` + `SetForegroundWindow`): 20/20 focused, 20/20 chosen, median
  38.0 / 34.53 ms.
- `hookkeys` model: 10/10 chosen, Explorer stayed foreground 10/10, overlay never focused 10/10,
  selection intact 10/10; it consumes only W/A/S/D, arrows, Enter and Esc while open.
- Focus returned to Explorer 20/20 in both strategies; selection stayed intact 20/20; Escape
  cancelled 10/10 with selection intact 10/10.

Caveats:

- `AttachThreadInput` is a deliberate foreground-lock bypass. It must be a last resort, not the
  default, and must be unwound in `finally`.
- The hook model changes global key behavior while the menu is open; install/remove it strictly.
- The selection can change between trigger and confirmation; re-read before acting.

---

## 8. D — Tray, background, single instance

**Decision: hidden JavaFX window + `Platform.setImplicitExit(false)` + AWT `SystemTray` + a file-lock
single instance.**

Evidence:

- First instance took the lock, stayed running with a hidden window, and showed 1 tray icon
  (`tray-first.jsonl`, JDK 25.0.4.1).
- Second instance refused to start and exited (`singleInstance=false`, `action=exit`).
- Only stderr output was the expected JavaFX "classes loaded from unnamed module" warning.
- Tray menu actions were wired but never clicked by a human.

Open work: move the lock out of `%TEMP%` into per-user app data; forward a second launch's command
line to the first instance instead of dropping it; verify tray clicks and double-click.

---

## 9. Simulated versus real input (important for trusting the numbers)

**Every key and mouse event used to drive the focus, hotkey and selection tests was synthetic,
injected with `SendInput`** (`spikes/win/Keys.java`). Nothing was typed on a physical keyboard.
Specifically:

| Test | Trigger | Menu keys | Focus setup |
|------|---------|-----------|-------------|
| `overlay` direct/attach | synthetic `Ctrl+Alt+F9` | synthetic W/D/S/A + Enter/Esc | harness `SetForegroundWindow` / `AttachThreadInput` |
| `hookkeys` | menu opened **programmatically**, not by a hotkey | synthetic D + Enter | harness forces Explorer foreground |
| `hotkey` | synthetic `Ctrl+Alt+F9` / `F10` chords | n/a | spike's own test frame focused by harness |
| `mouse` | synthetic `Ctrl`+middle click | n/a | harness restores pointer/focus |
| A1 selection | synthetic `Ctrl+A` / clicks | n/a | harness focuses Explorer |
| A2 argv | `ProcessBuilder` / direct launcher call | n/a | no Explorer UI |

**Could simulation have made Windows grant foreground focus more easily?** Possibly, and this is
not settled:

- `SendInput` events carry `LLKHF_INJECTED`; Windows' foreground-lock rules are not documented to
  treat injected input as equivalent to a physical key, but the harness also calls
  `SetForegroundWindow`/`AttachThreadInput` itself and the desktop was idle. Those are not normal
  user conditions.
- The `direct` strategy's 20/20 may be optimistic: a background app calling `SetForegroundWindow`
  after a real hotkey can be denied by the foreground lock. `RegisterHotKey` may or may not give the
  app the "last input" privilege; that is exactly what needs a real-key test.
- `attach` explicitly bypasses the lock, so its success does not prove that `direct` works in the
  field.
- Low-level hooks see injected input; a hook that filters `LLKHF_INJECTED` would behave differently
  with a real keyboard.
- There was no antivirus/EDR interference, no UAC prompt, no full-screen game, no remote desktop.

**Real-key checklist (needs your hands; 20 tries per focus strategy):**

1. Open a real Explorer window with **three tabs** to `ten`, `mixed`, `images`; select 10 items in
   the active tab.
2. Start the overlay in `direct` mode. Use the **physical keyboard only** (no automation).
3. For each of 20 tries: press the real hotkey, wait for the menu, press `D` (Right) then `Enter`.
   Record for each try: menu appeared (Y/N), overlay visibly focused (Y/N), correct destination
   chosen (Y/N), focus returned to Explorer (Y/N), selection still 10 (Y/N), rough delay.
4. Repeat 20 tries in `attach` mode.
5. Repeat 20 tries in `hookkeys` mode, but **do not** click the overlay. Record whether Explorer's
   own selection/caret reacts to `W/A/S/D` or `Enter` while the menu is open (it must not).
6. Press `Escape` 10 times in each mode; record whether the menu closes and Explorer keeps the
   selection.
7. Report the counts out of 20 and every failed try's mode + step. A single strategy that is not
   20/20 with real keys should not be the default.

---

## 10. Dependencies (pinned versions)

All versions are explicit properties; there are no ranges and no snapshot dependencies. Verify the
latest patch at the start of 4B and re-check licenses before shipping.

| Dependency | Version | Used for |
|------------|---------|----------|
| JavaFX (controls, fxml, graphics, `win`) | 27.0.1 | UI, overlay, tray window |
| JNA + jna-platform | 5.17.0 | Shell COM, Win32, hooks, `RegisterHotKey` |
| JNativeHook | 2.2.2 | non-consuming global hook comparison (fallback only) |
| SLF4J API | 2.0.20 | logging facade |
| Logback classic | 1.5.38 | logging implementation |
| SQLite JDBC | 3.54.1.0 | app database |
| JUnit Jupiter | 5.14.5 | tests |
| Maven Compiler Plugin | 3.14.0 | build |
| Maven Surefire Plugin | 3.5.6 | tests |
| JavaFX Maven Plugin | 0.0.8 | app run |
| build-helper-maven-plugin | 3.6.0 | spikes only (adds app sources) |

---

## 11. Security notes for the hook-based key fallback

The fallback is a global `WH_KEYBOARD_LL` hook, installed **only while the menu is open**:

- **What it can see:** every key event system-wide while installed: virtual-key code, scan code,
  injected flag, timestamp, and extra info. That is enough to reconstruct typed text. The spike
  stores only counts and the fixed test keys; production must never log key content, never persist
  it, and never send it anywhere.
- **What it consumes:** only `W`, `A`, `S`, `D`, the four arrows, `Enter` and `Esc`. Everything else
  is passed through with `CallNextHookEx`.
- **Scope risk:** it is global, not per-window. If focus changes while the menu is open, those keys
  are still swallowed. Check that the expected Explorer window is still foreground before consuming,
  and auto-close on focus loss.
- **Hook latency:** the callback must return immediately. The spike posts the key to the JavaFX
  thread and returns 1; keep it that way. A slow hook can stall input system-wide; Windows may
  remove it after `LowLevelHooksTimeout`, but the user experience is still bad.
- **Lifecycle:** install in `try`, remove in `finally`, remove on cancel/close, and let process exit
  clean it up. A crash should not leave the hook behind (the OS removes hooks when the owning
  process dies), but a hang can.
- **Injected input:** decide whether to ignore `LLKHF_INJECTED` in production. Ignoring it reduces
  synthetic-input abuse but also breaks automation and accessibility tools.
- **Trust:** a global keyboard hook is indistinguishable from a keylogger to security software.
  Expect antivirus/EDR warnings; sign releases, disclose the behavior, keep it **off by default**,
  and prefer `RegisterHotKey` + focus.
- **Elevated windows:** whether a medium-integrity hook sees input destined for elevated windows is
  **untested**. Do not claim it is blocked or that it works.

---

## 12. Limitations to tell users

- Only the **active tab** of the active Explorer window is read; other tabs are ignored.
- Two tabs with the same folder name are treated as ambiguous; the app will not guess.
- Libraries, This PC and some virtual folders have no file selection; the app will say so.
- Search results and Home may not be readable; use Send To there.
- Paths longer than 260 characters are not proven to work.
- An **elevated** Explorer is not supported; run both at the same integrity.
- The selection can change between the hotkey and the action; the app re-checks before moving files.
- The global hotkey may already be taken; the app must offer a rebind.
- The overlay may fail to take focus over some apps (full-screen games, UAC secure desktop, some
  remote sessions); the fallback is the no-focus hook, which is opt-in.
- The mouse trigger is off by default and may conflict with middle-click gestures.
- Send To is in **Show more options** on Windows 11, not the new menu.
- Multi-select Send To may arrive as several launches; the app merges them.
- The overlay only handles the primary monitor correctly today; mixed-DPI multi-monitor is not done.
- No clipboard capture by default.

---

## 13. Everything still untested

The consolidated, ordered hands-on sheet is `docs/milestone-4-manual-tests.md`; fill its tables and
return them. The list below is the source of that sheet.

Tabs (all five probes); real-key focus trials; Send To UI with 10 files; Send To in search/Home;
verb multi-select (retired); >260-character paths; long paths on a long-path-enabled machine;
`search-ms` in the real UI; elevated Explorer; mixed-DPI/multi-monitor and scales other than 125%;
edge placement visually; click-through/outside-click and whether the full-screen stage blocks
Explorer; tray menu clicks and double-click; second-launch command-line forwarding; launcher
fallback when the app is not running; hotkey conflict/rebind UX; JNativeHook CPU/AV footprint; mouse
trigger in real Explorer; drag threshold; UAC; full-screen games; remote desktop; sleep/resume;
antivirus/EDR; keyboard layouts other than US (W/A/S/D are virtual-key names); high contrast;
screen readers; 1000+ item selections; network paths; OneDrive placeholders; zip/compressed folders;
Recycle Bin; clipboard (not built); drag-and-drop.

---

## 14. Milestone 4B plan (small steps)

1. **Guarded tab probe.** Run `docs/milestone-4-manual-tests.md` §1 with
   `spikes.shell.TabManual`, which writes `results/manual-tabs.jsonl`. Decide duplicate-name
   behavior and whether Shell.Application lists every tab.
2. **Real-key focus trials.** Run the sheet §2 (20x direct, 20x attach, 20x hook). Pick the
   default from the result, not from the synthetic run.
3. **Send To hands-on.** Run sheet §3 with 10 files, search results and Home. If Explorer launches
   once per file, add burst merging to the receiver; if it launches once with 10 paths, keep it
   simple.
4. **Overlay interaction.** Test outside-click, click-through, Escape, and whether Explorer gets the
   click after cancel; add a click-through region only if needed.
5. **Display matrix.** Run sheet §4: 100/150/175%, a second monitor, mixed DPI scales, negative
   coordinates; replace the primary-screen assumption with per-screen lookup.
6. **Long paths and elevation.** Test >260 on a long-path-enabled machine; document elevated
   Explorer as unsupported and show a clear message.
7. **Launcher fallback.** If the pipe is absent, start the app with the argv; implement second-launch
   handoff; test with the app closed, starting and running.
8. **Hotkey UX.** Rebind flow, error 1409 message, config persistence; test with a conflicting app.
9. **Clipboard decision.** Only if A1/A2 both fail in the field: build the explicit "use clipboard"
   action with the §4 warnings.
10. **Integration trial.** Wire the chosen path into the app behind a flag, run a daily-use trial,
    and only then remove the flag.

---

## 15. Environment changes made by the spikes (reversible)

| Change | Location | Status |
|--------|----------|--------|
| Explorer context-menu verb `RadialSpike` | `HKCU\Software\Classes\*\shell\RadialSpike` and `HKCU\Software\Classes\Directory\shell\RadialSpike` | **Removed** with `spikes/tools/unregister-verb.ps1`; both keys verified gone |
| Send To shortcut | `%APPDATA%\Microsoft\Windows\SendTo\Radial Photo Organizer (spike).lnk` | **Removed** with `spikes/tools/unregister-sendto.ps1`; verified absent |
| Single-instance lock | `%TEMP%\radial-spike-single.lock` | Removed |
| Verb fallback log | `%TEMP%\radial-spike-verb-fallback.log` | Not present |
| Scheduled tasks / Run entries | — | None found |
| Global hotkeys | — | Free; no spike process holds them |

No files in `C:\dev\spike-testdata` were moved or deleted. Nothing was installed; the launcher is
built with the in-box .NET Framework `csc.exe`.
