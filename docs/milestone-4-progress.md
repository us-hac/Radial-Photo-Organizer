# Milestone 4A — Research spike progress

Branch: `milestone-4` (from `v0.3-radial-menu`)
Environment used for spikes: Windows 11, 125% display scale, JDK 25.0.4.1.
All prototypes live in `spikes/`, outside the application Maven build. Nothing here is production code.

Status legend: **Not started** / **Partly written** / **Written, not run** / **Run with real results**

## Checklist

| ID | Spike | Status | Evidence in `spikes/results/` |
|----|-------|--------|-------------------------------|
| A1 | Read Explorer selection via Shell COM | **Run with real results** (tabs unverified) | `bench-01.jsonl`, `bench-10.jsonl`, `bench-315.jsonl`, `bench-ten-single.jsonl`, `scenarios.jsonl`, `scenarios2.jsonl`, `search.jsonl` |
| A2 | Send To / right-click verb launches app with paths | **Run with real results (launcher/receiver path; Explorer Send To UI unverified)** | `verb-*.jsonl`, `sendto.jsonl`, `sendto-summary.jsonl`, `sendto-unicode-summary.jsonl` |
| A3 | Clipboard fallback | **Analysis only, not tested** (deliberately not built) | — (no clipboard code) |
| B1 | `RegisterHotKey` (JNA) vs JNativeHook | **Run with real results** | `hotkey.jsonl` |
| B2 | Mouse-trigger feasibility (`Ctrl` + middle click) | **Run with real results** | `mouse.jsonl` |
| C1 | Transparent, always-on-top JavaFX stage over Explorer | **Run with real results** (placement measured) | `overlay.jsonl`, `display.jsonl` |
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
  20/20 runs. **This is a stale result, explained in §2.3 of the decision doc:** the earlier harness
  did not pass the target HWND, so the helpers read the foreground window. Current code passes it.
- Scenario sweep (`scenarios.jsonl`) passes: two windows (315 and 10, same HWND set), mixed types
  (30; 1 folder, 0 images), spaces+unicode folder (315 distinct, 0 missing on disk), no selection
  (0), second volume `Y:\pictures` (2), This PC, Libraries, Desktop, OneDrive Pictures (0 each).
  Fails: unicode folder could not open, spaces folder could not open, >260-char path not opened by
  Explorer, `shell:Home` could not open, `search-ms` window could not open.
- Retry sweep (`scenarios2.jsonl`): spaces folder **pass** (6/6), long item name **pass** (1/1),
  Quick Access CLSID namespace **pass** (0 selected, no error), unicode folder **pass after
  correcting the expectation** (5 files on disk, 5 selected), search results **fail** (no window
  appeared).
- `search.jsonl`: a separate manual search-results read succeeded once (`count=358`, `err=null`).

### A2 — Send To / right-click verb

- The registry verb `RadialSpike` was implemented for `*` and `Directory`, used
  `MultiSelectModel=Single`, and launched `native/VerbLauncher.exe` (named pipe
  `radial-spike-verb` → `VerbReceiver`). Single-file delivery worked; multi-file delivery through
  the verb was never proven. **The verb was removed** with `tools/unregister-verb.ps1`.
- `tools/register-sendto.ps1` creates a per-user Send To shortcut to the launcher;
  `tools/unregister-sendto.ps1` removes it. Both were run and verified.
- Two launches with 10 paths each produced **2 connections × 10 items** (`sendto.jsonl`), including
  spaces and `café crème`; `sendto-summary.jsonl` is `pass=true`.
- The `VerbReceiver` timing bug is fixed; new process→receive values are 138.16 / 116.46 ms and
  main→receive 19.33 / 16.84 ms. `verb-receiver-single.jsonl` is historical (pre-fix).
- Unicode evidence: the first run was corrupted by the receiver's console encoding; with
  `-Dstdout.encoding=UTF-8` it is preserved (`sendto-unicode-summary.jsonl`).
- **Not tested:** the real Explorer Send To UI with a multi-selection. The automated attempt failed
  because `FolderItems.InvokeVerb` is not available on this build (error 438). See the hands-on
  checklist in the decision doc.
- On Windows 11, Send To and the old registry verb are both in **Show more options**, not the new
  compact menu.

### A3 — Clipboard fallback

**Analysis only; deliberately not built.** The decision doc records why it is a last resort
(overwrites the clipboard, needs a synthetic `Ctrl+C` and focus/timing, copy-vs-cut semantics,
privacy, clipboard locks, elevated-app limits). There is no clipboard code and no result file.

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

`display.jsonl` (read-only placement probe):

- Windows scaling is **125%** (AppliedDPI 120); physical 1920x1080, JavaFX logical 1536x864,
  `outputScale=1.25`.
- Raw cursor (1278,425) / 1.25 = (1022.4,340), matching the logical cursor, so the overlay's
  physical-to-logical conversion is correct on this display.
- The production clamp keeps the 260 px ring fully inside the screen at all four corners; the centre
  is shifted by up to 130 px at the edges.
- Only one monitor and 125% were measured; mixed-DPI multi-monitor is still untested.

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

## Session 3 — A2 / A3 / C1 / final decisions

- **A2 Send To:** register/unregister scripts added and run. Launcher + receiver delivered
  2 × 10 paths with spaces and unicode; timing fixed. The real Explorer Send To click is still
  unverified (automation via `FolderItems.InvokeVerb` is unavailable, error 438). Checklist is in
  the decision doc.
- **A3:** analysis written; no code, marked **not tested**.
- **C1:** `DisplayProbe` measured 125% scaling, logical 1536x864, physical 1920x1080, `outputScale`
  1.25; cursor conversion matches; corner clamping keeps the ring on-screen.
- **Simulated vs real input:** documented that every key/mouse event was `SendInput`; a real-key
  20-try checklist is in the decision doc.
- **Final decision doc** now includes the A/B/C recommendation with fallbacks, pinned dependency
  versions, hook security notes, user-facing limitations, the untested list, and the 4B plan.

## Session 4 — consolidated manual test sheet

- Added `milestone-4-manual-tests.md` with the hands-on checks in design order: tabs, real-key
  hotkey/focus, Send To, placement at other scales and monitors.
- Added two **manual instrumentation** classes (not new research spikes, no synthetic input):
  - `spikes.shell.TabManual` — waits, then reads the foreground Explorer window's resolved
    `activeTab`, candidate count, selection count and first/last path; appends JSON to
    `spikes/results/manual-tabs.jsonl`.
  - `spikes.hotkey.ManualOverlay` — waits for a real `Ctrl+Alt+F9`, opens the real menu, records
    focus/selection outcome per trial; appends JSON to `spikes/results/manual-overlay.jsonl`.
- No manual test has been run. The tab and real-key results are still **unverified**; the sheet
  defines what to fill in.
- Send To and placement reuse the existing receiver/`DisplayProbe`, with `Tee-Object` into
  `spikes/results/manual-*.jsonl`.

## Read-only / cleanup status (as of this audit)

- `C:\dev\spike-testdata` was only read; nothing moved or deleted.
- HKCU verb `RadialSpike` was removed from both `*` and `Directory` with
  `spikes/tools/unregister-verb.ps1`; verification reports both keys gone.
- The Send To shortcut was created for the test and **removed afterwards** with
  `unregister-sendto.ps1`; `Test-Path` reports false.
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
| `30f50ac` | A1 gap closure (tabs, stale bench, scenario classification, matrix) |
| `f368aab` | A2 Send To prototype path and delivery evidence |
| `211ced6` | C1 overlay placement at 125% scaling |
| `4e8c88d` | Final decisions and 4B plan |
| (this commit) | Consolidated manual test sheet + manual instrumentation |
