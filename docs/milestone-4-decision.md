# Milestone 4 — Decisions (provisional, from spike results)

Status: provisional. Only spikes with saved output are treated as evidence. This document is
updated after every spike. Nothing in `spikes/` is production code.

Source of evidence: `spikes/results/*.jsonl`. Some files are UTF-16LE with a BOM; read them with
`Get-Content -Encoding Unicode`, not a UTF-8-only tool.

## Summary of provisional direction

| Area | Provisional choice | Confidence |
|------|--------------------|------------|
| A. Selected files | Shell COM read of the active Explorer window, in-process JNA; registry verb as an explicit "send to organizer" path; clipboard still to be tried | Medium-high for read, low for verb multi-select |
| B. Global shortcut | `RegisterHotKey` via JNA for the keyboard trigger; JNativeHook only if a non-consuming hook is required; mouse trigger is technically feasible | High |
| C. Overlay | Transparent, layered, topmost JavaFX stage sized to the screen; get focus then return it; keep the no-focus keyboard-hook model as a fallback | Medium-high |
| D. Background | JavaFX with `Platform.setImplicitExit(false)` + AWT `SystemTray` + file-lock single instance | Medium |

---

## A1 — Reading the Explorer selection (Shell COM)

**Decision: use Shell COM through jna-platform's `IDispatch` proxy, in-process, read-only.**

Evidence:

- In-process JNA is the fastest correct path at every size measured: median 31.74 ms (1 file),
  66.70 ms (10), 821.17 ms (315). Paths-only drops that to 23.61 / 36.50 / 460.23 ms.
- A long-running PowerShell helper is competitive at small sizes (12.0 / 23.49 ms) but much slower
  at 315 (414.18 ms) and failed single-select mode; a new PowerShell process per call costs ~1 s.
- A separate JNA helper process costs a cold start and was slower than in-process.
- Correctness held for two windows, mixed folders and files, spaces, unicode (315 items, 315
  distinct, 0 missing on disk), no selection, and a second volume.

Known limits to design around:

- Active-tab disambiguation depends on `ShellTabWindowClass` text; duplicate display names are
  reported as ambiguous rather than guessed.
- The unicode folder case was flaky: one run could not open it, a later run selected 5 of 6.
- Explorer did not open a >260-character item path from the harness; long-path behavior is unproven.
- `search-ms` result windows did not appear reliably; a separate manual read once returned 358 items.
- `shell:Home` did not open, although the Quick Access CLSID namespace did.
- Reading 315 items takes ~0.5–0.8 s, so the UI must not block on it; read asynchronously and cache.

### A1 final selection matrix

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
| Unicode folder `café crème` | **5** (corrected; test said 6) | 5 | **Pass after fixing the expectation** | folder listing + `scenarios2` |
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

### Windows 11 tabs: what is known and what is not

**I have no saved tab result.** `TabProbe`, `TabProbe2`, `TabProbe3`, `TabOrderProbe` and
`TabSelectionCheck` print to stdout; none of their output was redirected into `spikes/results/`.
They may have been run interactively, but I cannot claim a result, so this is **unverified**.

How the code is meant to work:

1. `Shell.Application.Windows()` is assumed to expose one `ShellWindow` item per tab, with the
   same top-level `HWND` for tabs in one window.
2. The active tab is identified by walking the window's children and taking the text of the first
   `ShellTabWindowClass` (`ShellSelection.activeTabName`). If there is no such child, it falls back
   to the window title before ` - `.
3. `selectionForActive(hwnd)` collects every `ShellWindow` whose `HWND` matches, then matches each
   candidate's `LocationName` (or URL last segment) against that active-tab text. Exactly one match
   wins; duplicate names or no match produce an error.

Reliability is therefore bounded by three unverified assumptions: Shell.Application really lists
every tab, the first `ShellTabWindowClass` in enum order really is the active tab, and tab display
names are unique. Duplicate folder names are explicitly ambiguous. Production code must treat
`error != null` as "do not act", not as a readable selection (some spike probes were looser).

**Manual checklist (needs your hands; guarded `TabProbe` variant to be added in 4B):**

1. Open one Explorer window and create three tabs (`Ctrl+T`), navigating them to
   `spike-testdata\ten`, `spike-testdata\mixed`, and `spike-testdata\images`.
2. Select a different number of items in each tab (for example 1, 10, 315).
3. Make `mixed` the active tab and run the probe; report the returned `activeTab`, `candidates`,
   `count`, and any error.
4. Switch to `ten`, run again, then switch to `images`, run again. Report the same four values.
5. Open a second tab to the **same folder** as another tab and repeat; report whether it returns an
   ambiguity error instead of guessing.

### Why `bench-ten-single` shows 0 items for the helper transports

This file is **stale**, not a current bug:

- It lacks the `jna-paths-only` line that the current `SelectionBench` always emits, so it was
  produced by an earlier version of the harness.
- That earlier version asked the PowerShell per-call, PowerShell helper and JNA helper to read the
  selection **without passing the target HWND**. The helpers then fell back to the foreground
  window. The harness had already returned focus to the original window (Chrome), so all three read
  Chrome and returned 0.
- In-process JNA always passed the HWND, so it kept working, which matches the file.

The current code passes `target.hwnd()` to every transport (`-Hwnd` for the PowerShell script,
`select <hwnd>` for the helpers). The later `bench-01`, `bench-10` and `bench-315` runs show
0 failures and correct counts, which confirms the fix. I added a regression comment in
`SelectionBench.java`; no behavioural change was needed.

### Classification of the failing scenarios

- **Unicode folder** — **test expectation error, not a COM failure.** The folder contains
  `memo.txt` plus four PNGs, i.e. **5 files**, while `scenarios2` expected 6. It read 5 of 5
  correctly. The earlier "could not open folder" was a launcher/timing problem that disappeared on
  rerun.
- **Spaces folder** — **test/timing problem.** The first run could not open the window; the rerun
  read 6 of 6.
- **Over-260-character path** — **likely a real limitation, unproven.** Explorer did not open the
  path from the harness, so the selection read was never exercised. Needs a long-path-enabled
  machine and a manual check.
- **`shell:Home`** — **test/launcher problem.** The URI did not open; the Quick Access CLSID
  namespace did open and was readable with 0 items. Use the CLSID, not `shell:Home`.
- **`search-ms`** — **test/launcher/timing problem, not a COM read failure.** The harness could not
  make the search window appear reliably, but a manually opened search view was read successfully
  (`search.jsonl`, 358 items). Needs a manual confirmation in the real UI.

## A2 — Send To / verb path

**Decision: keep the registry verb as an explicit secondary "send to organizer" entry, but treat
multi-select routing as unproven and fix the timing math before relying on it.**

Evidence:

- The HKCU verb `RadialSpike` launches `native/VerbLauncher.exe`, which forwards argv over the
  `radial-spike-verb` named pipe to a single receiver.
- Single-file delivery worked for ASCII, spaces and unicode paths.
- The menu probe held a 10-item selection and recorded one successful verb invocation (2875 ms),
  but no receiver log shows 10 paths, and the Win32 popup enumeration saw 0 menu windows.

Open work:

- Register with `MultiSelectModel=Document` (or `Player`) and capture a 10-file invocation to see
  whether Explorer sends one argv list or one process per file.
- Fix the `fromProcessStartMs` / `fromMainMs` conversion (currently ~`-6.2e13`).
- Automate the Windows 11 XAML context menu with UI Automation, or accept a manual checklist.
- The launcher must fall back to launching the app if the pipe is unavailable; today it only writes
  a log line in `%TEMP%`.

**Send To:** not implemented. No creation script exists; only cleanup is covered.

## A3 — Clipboard fallback

**Decision: still to be spiked.** No clipboard code or result exists yet. It remains the lowest-cost
fallback if COM or verb routing fails on a user's machine (user copies files in Explorer, presses the
shortcut, app reads `CF_HDROP`).

## B1 — Global shortcut

**Decision: `RegisterHotKey` (JNA) for the primary keyboard trigger.**

Evidence:

- Registration succeeds; duplicate registration fails cleanly with error 1409, which gives a clear
  "already in use" signal.
- Median activation latency 0.0 ms and the chord is consumed, so it cannot type into Explorer.
- JNativeHook also works (2.0 ms median) but does **not** consume the chord — the focused app still
  received it. That is useful only for the no-focus overlay model, where the hook must consume
  specific keys itself.

Caveats:

- `RegisterHotKey` needs a message loop on the registering thread (the spike uses its own thread).
- A user may already own the combination; the app must handle 1409 and offer a rebind.
- JNativeHook's global hook has a wider system footprint and was not profiled for CPU or antivirus
  behavior.

## B2 — Mouse trigger

**Decision: technically feasible, but keep it off by default / optional.**

Evidence:

- `Ctrl` + middle click is visible to a `WH_MOUSE_LL` hook with the modifier state available, and
  returning 1 suppresses delivery to the foreground app.
- Pointer and focus were restored cleanly.

Not yet tested: a real Explorer window, drag/threshold behavior, interaction with vendor mouse
utilities, and whether consuming a middle click breaks Explorer's own middle-click actions.

## C1 — Transparent overlay

**Decision: transparent, undecorated, always-on-top JavaFX stage over the full visual bounds.**

Evidence:

- The real `RadialMenu` rendered over a live Explorer window with a 10-item selection.
- The stage is `WS_EX_TOPMOST | WS_EX_LAYERED` (`0x80008`), so it is both topmost and transparent.

Not yet tested: monitor layouts other than the primary display, negative coordinates, and whether
the full-screen transparent scene blocks clicks to Explorer while it is shown. If it does, the stage
must be hidden on cancel and/or use a click-through region.

## C2 — Keyboard input

**Decision: prefer taking focus with a transparent stage (both `direct` and `attach` worked), with
the no-focus `WH_KEYBOARD_LL` model as a fallback.**

Evidence:

- 20/20 focus and 20/20 selection for both `direct` and `attach`; medians ~35–39 ms.
- The hook model also got 10/10 selections while Explorer stayed foreground; it consumes only
  W/A/S/D, arrows, Enter and Esc while the menu is open.

Caveats:

- Focus stealing relies on `AttachThreadInput` / `SetForegroundWindow`; Windows foreground-lock rules
  were not stress-tested against real user activity.
- The hook model changes global key behavior while the menu is open and must be installed/removed
  strictly; a crash must not leave it installed.

## C3 — Focus return and selection preservation

**Decision: restore the previous foreground window after closing the overlay.**

Evidence:

- Focus returned to Explorer 20/20 in both focus strategies; selection stayed intact 20/20.
- Escape cancelled 10/10 with selection intact 10/10.
- The no-focus model never took focus at all (10/10) and kept the selection 10/10.

Caveat: the spikes only read the selection. A real move/copy operation must re-check the selection
before acting, because the user can change it between trigger and confirmation.

## D — Tray, background, single instance

**Decision: hidden JavaFX window + `Platform.setImplicitExit(false)` + AWT `SystemTray` + a
file-lock single instance.**

Evidence:

- First instance got the lock, stayed running with a hidden window, and exposed a tray icon
  (`supported=true`, 1 icon, JDK 25.0.4.1).
- A second instance refused to start and exited (`singleInstance=false`).
- The only stderr output was the expected "classes loaded from unnamed module" JavaFX warning.

Open work: verify tray menu actions by hand, decide the lock's real location (per-user data, not
`%TEMP%`), and add a way to forward a second launch's command line to the first instance instead of
silently dropping it.

---

## Environment changes made by the spikes (must be reversible)

| Change | Location | Status |
|--------|----------|--------|
| Explorer context-menu verb `RadialSpike` | `HKCU\Software\Classes\*\shell\RadialSpike` and `HKCU\Software\Classes\Directory\shell\RadialSpike` | **Removed** with `spikes/tools/unregister-verb.ps1`; both keys verified gone |
| Send To shortcut | `%APPDATA%\Microsoft\Windows\SendTo\Radial Photo Organizer (spike).lnk` | Not present |
| Single-instance lock | `%TEMP%\radial-spike-single.lock` | Removed |
| Verb fallback log | `%TEMP%\radial-spike-verb-fallback.log` | Not present |
| Scheduled tasks / Run entries | — | None found |
| Global hotkeys | — | Free; no spike process holds them |

## Recommended next steps (in order)

1. Approve/redact the four hook result files and commit them.
2. Run `unregister-verb.ps1` after approval.
3. Spike A3 (clipboard `CF_HDROP`) — the only external-selection path not started.
4. Re-run A2 with `MultiSelectModel=Document` and capture one 10-file invocation.
5. Add a click-through / dismiss test for the full-screen transparent stage.
6. Decide whether the keyboard-hook model is a supported fallback or just a research note.
