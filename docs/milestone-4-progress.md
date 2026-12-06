# Milestone 4A — Research spike progress

Branch: `milestone-4` (from `v0.3-radial-menu`)
Environment used for spikes: Windows 11, 125% display scale, JDK 25.0.4.1.
All prototypes live in `spikes/`, outside the application Maven build. Nothing here is production code.

Status legend: **Not started** / **Partly written** / **Written, not run** / **Run with real results**

## Checklist

| ID | Spike | Status | Evidence in `spikes/results/` |
|----|-------|--------|-------------------------------|
| A1 | Read Explorer selection via Shell COM | **Run with real results** (tabs unverified) | `bench-01.jsonl`, `bench-10.jsonl`, `bench-315.jsonl`, `bench-ten-single.jsonl`, `scenarios.jsonl`, `scenarios2.jsonl`, `search.jsonl` |
| A2 | Send To / right-click verb launches app with paths | **Run with real results (single file only)** | `verb-single.jsonl`, `verb-receiver-single.jsonl`, `verb-menu-single.jsonl`, `verb-menu-probe.jsonl` |
| A3 | Clipboard fallback | **Not started** | — (no clipboard code, no result file) |
| B1 | `RegisterHotKey` (JNA) vs JNativeHook | **Run with real results** | `hotkey.jsonl` |
| B2 | Mouse-trigger feasibility (`Ctrl` + middle click) | **Run with real results** | `mouse.jsonl` |
| C1 | Transparent, always-on-top JavaFX stage over Explorer | **Run with real results** | `overlay.jsonl` |
| C2 | Receive keyboard input in the overlay | **Run with real results** | `overlay.jsonl`, `hookkeys.jsonl`, `hookkeys2.jsonl` |
| C3 | Return focus / preserve Explorer selection | **Run with real results** | `overlay.jsonl`, `hookkeys.jsonl` |
| D | Tray icon, background mode, single instance | **Run with real results** | `tray-first.jsonl`, `tray-second.jsonl`, `tray-first.err.txt` |

Supporting probe classes that were exploratory and do **not** have their own saved result
(`Probe`, `SetupCheck`, `TabProbe*`, `TabSelectionCheck`, `TabOrderProbe`, `KeysUnicode`,
`FocusCheck`, `InputProbe`, `SelectionModes*`, `ChildProbe`, `HelperCheck`, `LongNameCheck`,
`SearchCheck`, `SelectionHelperServer`, `OverlayMain`, `HookKeysMain`) are considered scaffolding,
not completed spikes.

## Per-spike notes

### A1 — Shell COM selection read

- Reads the active Explorer window's selection read-only through `Shell.Application` via
  jna-platform's late-bound `IDispatch` proxy (`ShellSelection.java`).
- Disambiguates multiple tabs by matching the active tab name (`ShellTabWindowClass`).
- Benchmarks (median ms, 20 runs, all zero failures unless noted):

  | Method | 1 file | 10 files | 315 files |
  |--------|-------:|---------:|----------:|
  | JNA in-process | 31.74 | 66.70 | 821.17 |
  | JNA paths only (`details=false`) | 23.61 | 36.50 | 460.23 |
  | PowerShell, new process per call | ~1096 | ~1087 | ~1533 |
  | One long-running PowerShell helper | 12.00 | 23.49 | 414.18 |
  | One long-running JNA helper process | 43.01 | 73.47 | 806.55 |

- `bench-ten-single.jsonl`: single-selection mode works only for in-process JNA (31.70 ms,
  0 failures). The PowerShell-per-call and both helper transports recorded 0 selected items on
  20/20 runs even though setup confirmed 1 — **failure** for helper transports in single-select mode.
- Scenario sweep (`scenarios.jsonl`) passes: two windows (315 and 10, same HWND set), mixed types
  (30; 1 folder, 0 images), spaces+unicode folder (315 distinct, 0 missing on disk), no selection
  (0), second volume `Y:\pictures` (2), This PC, Libraries, Desktop, OneDrive Pictures (0 each).
  Fails: unicode folder could not open, spaces folder could not open, >260-char path not opened by
  Explorer, `shell:Home` could not open, `search-ms` window could not open.
- Retry sweep (`scenarios2.jsonl`): spaces folder **pass** (6/6), long item name **pass** (1/1),
  Quick Access CLSID namespace **pass** (0 selected, no error), unicode folder **partial/fail**
  (5 of 6 selected), search results **fail** (no window appeared).
- `search.jsonl`: a separate manual search-results read succeeded once (`count=358`, `err=null`).

### A2 — Send To / right-click verb

- Implemented as an HKCU context-menu verb named `RadialSpike` for `*` and `Directory`
  (see `tools/register-verb.ps1`), launching `native/VerbLauncher.exe`, which forwards argv over the
  `radial-spike-verb` named pipe to `VerbReceiver.java`.
- Single-file delivery **works**: `verb-receiver-single.jsonl` recorded one path each for
  ASCII, spaces (`my holiday photos\beach 01.png`) and unicode (`café crème\unicode-01.png`).
- The launcher's latency field is broken: `fromProcessStartMs` / `fromMainMs` are large negative
  numbers (~`-6.2e13`). `count` and `argv` are correct.
- Context-menu invocation was exercised once (`verb-menu-single.jsonl`:
  `selected=10`, `invoked`, label `RadialSpike`, `elapsedMs=2875`), but the Win32 popup enumeration
  saw 0 menu windows (`verb-menu-probe.jsonl`: `menu-windows=0`, `classes=[]`), so the Windows 11
  XAML menu needs a UI Automation step that is not saved in `spikes/`.
- **Multi-file delivery through the verb is not verified.** Registered with
  `MultiSelectModel=Single`; no result file shows 10 paths arriving from one invocation.
- **Send To is not implemented** as a test path. Only `unregister-verb.ps1` knows about a Send To
  shortcut (`Radial Photo Organizer (spike).lnk`); no script creates it, and it is not present.

### A3 — Clipboard fallback

**Not started.** A repository-wide search for clipboard APIs (`CF_HDROP`, `GetClipboard`,
`Set-Clipboard`, `Get-Clipboard`, WinForms clipboard) found nothing.

### B1 — Global shortcut

`hotkey.jsonl` (UTF-16LE):

- Baseline: focused test window receives the whole `Ctrl+Alt+F9` chord (`f9Events=1`).
- `RegisterHotKey`: succeeds; a second registration of the same combination fails with
  `GetLastError=1409` (`ERROR_HOTKEY_ALREADY_REGISTERED`).
- `RegisterHotKey` latency: 20/20 fired, median 0.0 ms; focused app saw 0 `F9` (key consumed).
- JNativeHook: registered; observed 60 key events for 20 chords; focused app still saw 20 `F10`
  (non-consuming); median hook latency 2.0 ms; coarse send-to-read 7.5 ms.
- Conflict: while another `RegisterHotKey` reserved `Ctrl+Alt+F10`, JNativeHook still fired and the
  focused app saw 0 `F10`.
- Foreground was restored to Chrome in every run.

### B2 — Mouse trigger

`mouse.jsonl` (UTF-16LE):

- `Ctrl` + middle click: hook saw 1 down / 1 up, `ctrlSeen=true`, and the test window still received
  the click (`frameClicks=1`).
- With the hook consuming: test window delta 0, hook saw 2 downs — **consume works**.
- Pointer and foreground restored afterward.

### C1 — Transparent always-on-top stage

`overlay.jsonl`:

- Real `RadialMenu` hosted in a transparent, undecorated, always-on-top full-visual-bounds stage
  over a live Explorer window with 10 items selected.
- Window style observed: `exStyle=0x80008` = `WS_EX_TOPMOST (0x8)` + `WS_EX_LAYERED (0x80000)`;
  `toolWindow=false`, `appWindow=false`, `noActivate=false`.

### C2 — Keyboard input

`overlay.jsonl`:

- Strategy `direct` (show + `requestFocus`): 20/20 focused, 20/20 chosen, median
  hotkey→focus 39.0 ms, show→focus 35.42 ms.
- Strategy `attach` (`AttachThreadInput` + `SetForegroundWindow`): 20/20 focused, 20/20 chosen,
  median 38.0 ms / 34.53 ms.
- Alternative no-focus model (`hookkeys.jsonl`/`hookkeys2.jsonl`): `WH_KEYBOARD_LL` consumes only
  W/A/S/D, arrows, Enter, Esc while the menu is open; 10/10 chosen, Explorer kept foreground and the
  overlay never focused. Per-trial `menuOpen`/`stageFocused` print as `false` because they are logged
  after the menu closes.

### C3 — Focus return and selection preservation

`overlay.jsonl`:

- `direct`: focus returned to Explorer 20/20, selection intact 20/20.
- `attach`: focus returned 20/20, selection intact 20/20.
- Escape cancel: 10/10 cancelled, 10/10 selection intact.

`hookkeys.jsonl`:

- Explorer stayed foreground 10/10, overlay never focused 10/10, selection intact 10/10.

### D — Tray, background, single instance

- `tray-first.jsonl`: acquired `%TEMP%\radial-spike-single.lock` (`singleInstance=true`); hidden
  main window (`showing=false`, `implicitExit=false`); AWT `SystemTray` supported, 1 icon,
  JDK `25.0.4.1`; then auto-exited.
- `tray-second.jsonl`: second process refused to start (`singleInstance=false`, `action=exit`).
- `tray-first.err.txt` contains only the expected JavaFX warning:
  `Unsupported JavaFX configuration: classes were loaded from 'unnamed module'`.
- Tray `Open` / `Pause` / `Exit` and double-click were wired but **not clicked by a human**;
  only programmatic install was verified.

## Session 2 — A1 gap closure

- **Tabs:** no saved output exists for `TabProbe*` / `TabOrderProbe` / `TabSelectionCheck`, so the
  tab behaviour is **unverified**. The active-tab matching design and a manual checklist are in
  `milestone-4-decision.md`.
- **`bench-ten-single` zero-item helpers:** explained as a stale result. The earlier harness did not
  pass the target HWND, so the helpers read the foreground window (the user's original window).
  Current code passes the HWND; later benchmarks show 0 failures. A regression comment was added to
  `SelectionBench.java`; no behavioural change.
- **Scenario failures classified:**
  - unicode folder: **test expectation was wrong** — the folder has 5 files, not 6; 5/5 read.
  - spaces folder: **timing/launcher issue**; rerun read 6/6.
  - over-260 path: **likely real limitation**, untested.
  - `shell:Home`: **launcher/URI issue**; Quick Access CLSID works.
  - `search-ms`: **launcher/timing issue**; a manually opened search view read 358 items.
- The final A1 matrix is in `milestone-4-decision.md`.

## Read-only / cleanup status (as of this audit)

- `C:\dev\spike-testdata` was only read; nothing moved or deleted.
- HKCU verb `RadialSpike` was removed from both `*` and `Directory` with
  `spikes/tools/unregister-verb.ps1`; verification reports both keys gone.
- Send To has **no** spike shortcut.
- No scheduled tasks, no `HKCU\...\Run` spike entries, no leftover Explorer windows on
  `spike-testdata`, no `radial-spike-single.lock`, no verb fallback log.
- `Ctrl+Alt+F9` and `Ctrl+Alt+F10` are currently free; no spike process is still running.

## Approvals

1. **Done** — the four hook result files were inspected (test events only; no captured keystrokes
   or mouse activity), approved, and committed.
2. **Done** — `spikes/tools/unregister-verb.ps1` ran and both HKCU verb keys are gone (verified).

## Commit log (this session)

| Commit | Contents |
|--------|----------|
| `9293bb3` | WIP: Milestone 4A spikes (unverified) |
| `4d2dbb0` | Approved hook result files |
| `9304a7f` | HKCU verb cleanup + progress update |
| (next) | A1 gap closure (tabs, stale bench, scenario classification, matrix) |
