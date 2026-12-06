# Milestone 4A — consolidated manual test sheet

This sheet contains every hands-on check from `docs/milestone-4-decision.md`, in the order that
matters for the design:

1. **Tabs** — can the active tab be identified and its selection returned?
2. **Real-key hotkey and focus** — does a physical `Ctrl+Alt+F9` open the menu, and which focus
   strategy works?
3. **Send To** — does a real Send To click deliver all selected paths?
4. **Placement** — does the overlay centre correctly at other scales and on a second monitor?

The results decide the 4B plan:

- tabs work + real focus mostly works → hotkey + Shell COM + transparent menu + tray, hook fallback;
- real focus unreliable → hook-based key capture becomes the main method;
- tabs fail → a different active-tab lookup or selection source is needed.

## Rules for every test

- Use **real key presses and real mouse clicks**. Do not use AutoHotkey, SendInput, PowerShell
  key injection, or any automation for the actions being tested.
- The hotkey must open the menu. If it does not, that is a failed try; record it.
- Start each probe from `C:\dev\RadialPhotoOrganizer` in PowerShell and leave that window open.
- Do not run two probes at once. Only one process may own `Ctrl+Alt+F9`.
- Results are appended automatically to `spikes/results/`; do not delete them between runs.
- If a usage limit stops you, every completed trial is already on disk.
- `C:\dev\spike-testdata` is read-only: select files, never move or delete them.

The two manual-only harnesses added for this sheet are `spikes.shell.TabManual` (read-only tab
report) and `spikes.hotkey.ManualOverlay` (real-key overlay logger). They are test instrumentation,
not new research spikes, and they never synthesise input.

---

## 0. Build once (includes `mvn clean`)

Run this once in the PowerShell window you will keep using. If you edit anything under `spikes/`,
run it again.

```powershell
cd C:\dev\RadialPhotoOrganizer
New-Item -ItemType Directory -Force spikes\results | Out-Null

& "C:\tools\apache-maven-3.10.0\bin\mvn.cmd" -q -f spikes\pom.xml clean compile dependency:build-classpath "-Dmdep.outputFile=target\cp.txt"
if ($LASTEXITCODE -ne 0) { throw "spikes build failed" }

$cp = "spikes\target\classes;" + (Get-Content spikes\target\cp.txt -Raw).Trim()
$java = "C:\Program Files\Microsoft\jdk-25.0.4.101-hotspot\bin\java.exe"

Write-Output "build ok; classpath chars=$($cp.Length)"
```

`clean` is required here. The later tests reuse `spikes\target\classes` and `spikes\target\cp.txt`;
they do not need another `mvn clean`.

---

## 1. Tabs — active-tab identification and returned selection

### 1.1 Setup

Use **one** Explorer window with three tabs. Create the tabs with real `Ctrl+T`, and select items
with real mouse clicks (`Ctrl+click`, `Shift+click` or `Ctrl+A`).

| Tab (left to right) | Folder | Select exactly | How |
|---------------------|--------|----------------|-----|
| A | `C:\dev\spike-testdata\one` | **1** file | click the only file |
| B | `C:\dev\spike-testdata\ten` | **10** files | click first, `Shift+click` tenth |
| C | `C:\dev\spike-testdata\mixed` | **30** files | `Ctrl+A` |

These are the real folder sizes in the read-only test data: `one` = 1, `ten` = 10, `mixed` = 30.
Do not create or change files in `spike-testdata`.

Keep the Explorer window in front. Do not open a second Explorer window for the first three runs.

### 1.2 Command (one run per tab)

```powershell
& $java "-Dstdout.encoding=UTF-8" "-Dstderr.encoding=UTF-8" "--enable-native-access=ALL-UNNAMED" -cp $cp spikes.shell.TabManual --delay=6 --out=spikes\results\manual-tabs.jsonl
```

What to do:

1. Start the command from the terminal.
2. **Immediately click the tab under test** and leave Explorer in front. Do not click anything else.
3. Watch the terminal's `reading in 6s ...` countdown. When it reaches 0, the probe reads the
   foreground Explorer window and exits.
4. Repeat for Tab A, Tab B and Tab C — **3 runs**.
5. For the duplicate-name case, open a **second tab** to `ten`, select **5** files, make that tab
   active, and run once more — **1 run**.

Each run appends one JSON line to `spikes/results/manual-tabs.jsonl`. The console also prints it.

### 1.3 What to report

Fill one row per run. `activeTab` and `candidateTabs` are in the JSON. `first`/`last` are the first
and last returned paths; they tell you **which tab's files came back**.

| Run | Tab active (folder) | Expected count | `activeTab` reported | `candidateTabs` | `count` | `error` (or none) | First path from active tab? | Last path from active tab? | Pass? |
|-----|---------------------|---------------:|----------------------|----------------:|--------:|-------------------|-----------------------------|----------------------------|-------|
| A | `one` | 1 |  |  |  |  |  |  |  |
| B | `ten` | 10 |  |  |  |  |  |  |  |
| C | `mixed` | 30 |  |  |  |  |  |  |  |
| D (duplicate `ten`) | `ten` (second tab) | 5, or a clear ambiguity error |  |  |  |  |  |  |  |

Pass means: count matches the active tab, and the first/last paths are inside that folder. For the
duplicate case, pass means an `ambiguous active tab` error; a guessed count is a failure.

Also report:

- Did `candidateTabs` match the number of tabs in the window (3 for A/B/C, 4 for D)? **Yes / No**
- Did the foreground title show the expected tab before the read? **Yes / No**
- Any run where `isExplorer` was false: **run letter + message**
- Does `Shell.Application` appear to expose one item per tab, or one per window? **one per tab /
  one per window / unclear**

---

## 2. Real-key hotkey and focus (20 tries per strategy)

### 2.1 Setup

One Explorer window, the three tabs from Test 1 (close the duplicate `ten` tab used for run D first):

- `one` with 1 file selected,
- `ten` with **10** files selected (make this the active tab for every trial),
- `mixed` with all 30 selected.

Keep the selection on `ten` for every trial. The probe reads that tab's selection before and after
the menu, and records the `activeTab` name it resolved, so you can confirm the selection came from
the active tab rather than from the window title.

The hotkey is **`Ctrl+Alt+F9`**. The menu opens at the real pointer. Use the **physical keyboard
only**: `W`/`A`/`S`/`D` or arrow keys, `Enter` to choose, `Esc` to cancel.

### 2.2 Commands

Run these one at a time. Each command opens a probe and waits for real hotkeys.

**Direct focus (20 trials):**

```powershell
& $java "-Dstdout.encoding=UTF-8" "-Dstderr.encoding=UTF-8" "--enable-native-access=ALL-UNNAMED" -cp $cp spikes.hotkey.ManualOverlayMain --mode=direct --trials=20 --tag=direct-125
```

**Attach focus (20 trials):**

```powershell
& $java "-Dstdout.encoding=UTF-8" "-Dstderr.encoding=UTF-8" "--enable-native-access=ALL-UNNAMED" -cp $cp spikes.hotkey.ManualOverlayMain --mode=attach --trials=20 --tag=attach-125
```

**Hook / no-focus fallback (20 trials):**

```powershell
& $java "-Dstdout.encoding=UTF-8" "-Dstderr.encoding=UTF-8" "--enable-native-access=ALL-UNNAMED" -cp $cp spikes.hotkey.ManualOverlayMain --mode=hook --trials=20 --tag=hook-125
```

Each probe writes to `spikes/results/manual-overlay.jsonl` (one JSON line per trial) and prints the
same line to stderr. It exits after 20 completed trials.

Before the scored runs, smoke-test each mode with two trials (not counted in the 20). This proves the
probe itself works before you spend 60 hotkey trials:

```powershell
& $java "-Dstdout.encoding=UTF-8" "-Dstderr.encoding=UTF-8" "--enable-native-access=ALL-UNNAMED" -cp $cp spikes.hotkey.ManualOverlayMain --mode=direct --trials=2 --tag=smoke-direct
& $java "-Dstdout.encoding=UTF-8" "-Dstderr.encoding=UTF-8" "--enable-native-access=ALL-UNNAMED" -cp $cp spikes.hotkey.ManualOverlayMain --mode=attach --trials=2 --tag=smoke-attach
& $java "-Dstdout.encoding=UTF-8" "-Dstderr.encoding=UTF-8" "--enable-native-access=ALL-UNNAMED" -cp $cp spikes.hotkey.ManualOverlayMain --mode=hook --trials=2 --tag=smoke-hook
```

If a smoke run does not write two lines or the menu does not appear, stop and report the exact error
instead of starting the scored runs.

### 2.3 Exactly what to do per trial

For **direct** and **attach**:

1. Click the `ten` tab in Explorer with the real mouse and confirm 10 files are still selected.
   Explorer must be the foreground window.
2. Press the real `Ctrl+Alt+F9` and release it **once**.
3. If the menu appears at the pointer, press real `D` (Right), then real `Enter`.
4. Wait for the menu to close. Observe where focus goes.
5. Confirm the Explorer selection is still 10 files.
6. Repeat until the probe has printed 20 saved lines (the terminal shows each line as `saved: ...`).

Important: **every hotkey press with Explorer in front uses one of the 20 slots, even when the menu
fails to appear or fails to take focus.** That failure is the measurement, not a reason to retry the
same slot. The only press that does not use a slot is one the probe ignores because Explorer was not
the foreground window; in that case click Explorer and press again.

If the hotkey never opens the menu at all, stop and report it: the probe cannot log a key Windows
never delivered, and the run cannot produce a valid denominator.

For **hook**:

1. Same setup, `ten` tab with 10 files selected, Explorer in front.
2. Press real `Ctrl+Alt+F9` once. The menu must appear while **Explorer stays foreground**.
3. Press real `D`, then real `Enter`.
4. Check that Explorer's selection did **not** move and `Enter` did **not** open a file.
5. Repeat until the probe has printed 20 saved lines.

If a hotkey press is ignored because Explorer was not foreground, no line is written; click Explorer
and press again. If the hotkey never fires, record it manually; the probe cannot log a key it never
received.

### 2.4 Direct-focus results (20 rows)

The JSON fields are `menuShown`, `focused`, `chosen`, `focusNatural`, `focusRestored`,
`selectionKept`, `selectionBefore`, `selectionAfter`, `activeTab`, `error`. Copy `activeTab` and
`error` into Notes when they are not the expected `ten` / empty, and always copy a non-null `error`.

| # | Menu opened? | Overlay focused? | Chosen `D`? | Focus returned naturally? | Focus restored after probe? | Selection still 10? | Notes |
|---|--------------|------------------|-------------|---------------------------|-----------------------------|---------------------|-------|
| 1 |  |  |  |  |  |  |  |
| 2 |  |  |  |  |  |  |  |
| 3 |  |  |  |  |  |  |  |
| 4 |  |  |  |  |  |  |  |
| 5 |  |  |  |  |  |  |  |
| 6 |  |  |  |  |  |  |  |
| 7 |  |  |  |  |  |  |  |
| 8 |  |  |  |  |  |  |  |
| 9 |  |  |  |  |  |  |  |
| 10 |  |  |  |  |  |  |  |
| 11 |  |  |  |  |  |  |  |
| 12 |  |  |  |  |  |  |  |
| 13 |  |  |  |  |  |  |  |
| 14 |  |  |  |  |  |  |  |
| 15 |  |  |  |  |  |  |  |
| 16 |  |  |  |  |  |  |  |
| 17 |  |  |  |  |  |  |  |
| 18 |  |  |  |  |  |  |  |
| 19 |  |  |  |  |  |  |  |
| 20 |  |  |  |  |  |  |  |

Summary to report: **__ / 20** menu opened, **__ / 20** focused, **__ / 20** chosen, **__ / 20**
focus returned naturally, **__ / 20** selection kept.

### 2.5 Attach-focus results (20 rows)

Same columns as direct; use the `attach-125` rows.

| # | Menu opened? | Overlay focused? | Chosen `D`? | Focus returned naturally? | Focus restored after probe? | Selection still 10? | Notes |
|---|--------------|------------------|-------------|---------------------------|-----------------------------|---------------------|-------|
| 1 |  |  |  |  |  |  |  |
| 2 |  |  |  |  |  |  |  |
| 3 |  |  |  |  |  |  |  |
| 4 |  |  |  |  |  |  |  |
| 5 |  |  |  |  |  |  |  |
| 6 |  |  |  |  |  |  |  |
| 7 |  |  |  |  |  |  |  |
| 8 |  |  |  |  |  |  |  |
| 9 |  |  |  |  |  |  |  |
| 10 |  |  |  |  |  |  |  |
| 11 |  |  |  |  |  |  |  |
| 12 |  |  |  |  |  |  |  |
| 13 |  |  |  |  |  |  |  |
| 14 |  |  |  |  |  |  |  |
| 15 |  |  |  |  |  |  |  |
| 16 |  |  |  |  |  |  |  |
| 17 |  |  |  |  |  |  |  |
| 18 |  |  |  |  |  |  |  |
| 19 |  |  |  |  |  |  |  |
| 20 |  |  |  |  |  |  |  |

Summary to report: **__ / 20** menu opened, **__ / 20** focused, **__ / 20** chosen, **__ / 20**
focus returned naturally, **__ / 20** selection kept.

### 2.6 Hook-focus results (20 rows)

Use the `hook-125` rows. `focused` should be `false`; `selectionKept` should be true. For this table,
read **Explorer stayed foreground** from `focusNatural` (it is measured after the menu closes, and in
hook mode Explorer should never have lost focus), and a non-null `error` is a failed trial.

| # | Menu opened? | Explorer stayed foreground? | Chosen `D`? | Explorer did not react to `D`/`Enter`? | Selection still 10? | Notes |
|---|--------------|-----------------------------|-------------|----------------------------------------|---------------------|-------|
| 1 |  |  |  |  |  |  |
| 2 |  |  |  |  |  |  |
| 3 |  |  |  |  |  |  |
| 4 |  |  |  |  |  |  |
| 5 |  |  |  |  |  |  |
| 6 |  |  |  |  |  |  |
| 7 |  |  |  |  |  |  |
| 8 |  |  |  |  |  |  |
| 9 |  |  |  |  |  |  |
| 10 |  |  |  |  |  |  |
| 11 |  |  |  |  |  |  |
| 12 |  |  |  |  |  |  |
| 13 |  |  |  |  |  |  |
| 14 |  |  |  |  |  |  |
| 15 |  |  |  |  |  |  |
| 16 |  |  |  |  |  |  |
| 17 |  |  |  |  |  |  |
| 18 |  |  |  |  |  |  |
| 19 |  |  |  |  |  |  |
| 20 |  |  |  |  |  |  |

Summary to report: **__ / 20** menu opened, **__ / 20** Explorer stayed foreground, **__ / 20**
chosen, **__ / 20** no Explorer reaction, **__ / 20** selection kept.

### 2.7 Escape cancel (10 per strategy, after the 20-trial runs)

Run each mode again with `--trials=10`; press real `Esc` instead of `D`/`Enter`.

```powershell
& $java "-Dstdout.encoding=UTF-8" "-Dstderr.encoding=UTF-8" "--enable-native-access=ALL-UNNAMED" -cp $cp spikes.hotkey.ManualOverlayMain --mode=direct --trials=10 --tag=direct-esc
& $java "-Dstdout.encoding=UTF-8" "-Dstderr.encoding=UTF-8" "--enable-native-access=ALL-UNNAMED" -cp $cp spikes.hotkey.ManualOverlayMain --mode=attach --trials=10 --tag=attach-esc
& $java "-Dstdout.encoding=UTF-8" "-Dstderr.encoding=UTF-8" "--enable-native-access=ALL-UNNAMED" -cp $cp spikes.hotkey.ManualOverlayMain --mode=hook --trials=10 --tag=hook-esc
```

| Mode | Menu opened (of 10) | Esc closed it (of 10) | Focus returned (of 10) | Selection kept (of 10) | Notes |
|------|--------------------:|----------------------:|------------------------:|-----------------------:|-------|
| direct |  |  |  |  |  |
| attach |  |  |  |  |  |
| hook |  |  |  |  |  |

For these rows, `cancelled=true` is "Esc closed it", `menuShown` is "menu opened", `focusNatural` is
"focus returned", and `selectionKept` is "selection kept". The probe does not require a destination
choice in cancel trials.

---

## 3. Send To — real Explorer click with 10 files

### 3.1 Setup

1. Build the launcher if it is not already present (it is gitignored, not committed):

```powershell
if (-not (Test-Path spikes\native\VerbLauncher.exe)) {
    powershell -NoProfile -ExecutionPolicy Bypass -File spikes\tools\build-verblauncher.ps1
}
```

2. Register the per-user shortcut:

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File spikes\tools\register-sendto.ps1
```

3. Start the receiver in the same PowerShell window (it will print incoming launches):

```powershell
& $java "-Dstdout.encoding=UTF-8" "-Dstderr.encoding=UTF-8" "--enable-native-access=ALL-UNNAMED" -cp $cp spikes.shell.VerbReceiver --run-ms=900000 |
  Tee-Object -FilePath spikes\results\manual-sendto.jsonl -Append
```

If `Tee-Object` writes a UTF-16LE file in your shell, read it with
`Get-Content spikes\results\manual-sendto.jsonl`; that is expected and fine.

4. In Explorer, open `C:\dev\spike-testdata\ten`, select all **10** files with real `Ctrl+A`.
5. Right-click a selected file → **Show more options** → **Send to** →
   **Radial Photo Organizer (spike)**.

`Send To` is in the legacy **Show more options** menu on Windows 11, not the new compact menu.
The old registry verb was removed and is not part of this test.

### 3.2 What to do

- **Run 1:** exactly the 10-file `ten` case above. One Send To click.
- **Run 2 (search results):** press `Ctrl+E`/click the search box, search for `ten-`, select 10
  results, then Send To the same shortcut. One click. If Send To is unavailable, record `N/A`.
- **Run 3 (Home):** open **Home**, select 10 items if Home allows it, then Send To. One click. If
  Home does not allow a multi-selection, record `N/A`.
- Wait 3 seconds after each click. The receiver prints one `received` line per launcher process.
- **Do not** click Send To more than once per case.

### 3.3 What to report

| Case | View | Files selected | Menu path used | Launcher connections | `count` per connection | Total paths received | One launch with 10? | All paths correct? | Notes |
|------|------|---------------:|----------------|---------------------:|------------------------|----------------------|---------------------|--------------------|-------|
| 1 | `ten` folder | 10 | Show more options → Send to |  |  |  |  |  |  |
| 2 | Search results | 10 | Show more options → Send to |  |  |  |  |  |  |
| 3 | Home | 10 (or N/A) | Show more options → Send to |  |  |  |  |  |  |

`count` values come from the `received` JSON lines. If you see ten lines with `count:1`, that means
one process per file; if you see one line with `count:10`, that is one launch with all paths.

### 3.4 Cleanup (required)

Stop the receiver with `Ctrl+C`, then remove the shortcut:

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File spikes\tools\unregister-sendto.ps1
Test-Path (Join-Path ([Environment]::GetFolderPath('SendTo')) 'Radial Photo Organizer (spike).lnk')
```

Report the `Test-Path` result (`False` expected).

---

## 4. Placement at other scales and monitors

### 4.1 Setup

The machine currently uses **125%** on one 1920×1080 display. For each scale below, Windows may ask
you to sign out and back in; do that before testing.

- 100%
- 125% (baseline, already measured but repeat visually)
- 150%
- 175%

For each scale, put the pointer at five positions on the primary monitor: centre, top-left,
top-right, bottom-left, bottom-right.

### 4.2 Commands

**Display metrics (run once per scale, pointer at the centre):**

```powershell
& $java "-Dstdout.encoding=UTF-8" "-Dstderr.encoding=UTF-8" "--enable-native-access=ALL-UNNAMED" -cp $cp spikes.hotkey.DisplayProbe |
  Tee-Object -FilePath spikes\results\manual-display.jsonl -Append
```

**Overlay placement (one trial per pointer position):**

```powershell
& $java "-Dstdout.encoding=UTF-8" "-Dstderr.encoding=UTF-8" "--enable-native-access=ALL-UNNAMED" -cp $cp spikes.hotkey.ManualOverlayMain --mode=direct --trials=1 --tag=scale-100-centre
```

Change the `--tag` for each run: `scale-100-centre`, `scale-100-top-left`, `scale-100-top-right`,
`scale-100-bottom-left`, `scale-100-bottom-right`, then the same for `125`, `150`, `175`.

### 4.3 What to do per run

1. Set the scale and sign in if Windows asks.
2. Put the real pointer at the named position on the primary monitor.
3. Start the overlay command, then click the Explorer window once (real click) so Explorer is
   foreground.
4. Press real `Ctrl+Alt+F9`. The menu must appear.
5. Observe: is the ring centred on the pointer (except at the corners, where the clamp shifts it)?
   Is the whole 260-logical-px ring visible? Does it keep the same **logical** size (physical size
   grows with the scale, for example ~325 physical px at 125%)?
6. Press real `Esc` to close. The probe logs one trial and exits.
7. Repeat **5 positions per scale** (20 runs total).

### 4.4 Second monitor

1. Attach a second monitor and set it to a **different** scale from the primary (for example primary
   125%, second 100%).
2. Run `DisplayProbe` with the pointer on the second monitor. It reports the **primary** JavaFX
   screen; note that it will not describe the second monitor exactly.
3. Put the pointer at the second monitor's centre, top-left and bottom-right; for each, run the
   overlay with `--tag=second-100-centre` etc., press the hotkey, observe, press `Esc`.
4. Repeat with the second monitor positioned to the **left** of the primary (negative coordinates)
   for one run.

Expected current behavior: the spike uses `Screen.getPrimary()` and the primary scale, so a second
monitor with a different scale is expected to be wrong. Record exactly how it is wrong; do not try
to fix it during the test.

### 4.5 What to report

| Scale | Monitor | Pointer position | `DisplayProbe` scale / logical bounds | Menu appeared? | Centred on pointer? | Ring fully visible? | Logical size 260 px / physical size as expected? | Notes |
|------:|---------|------------------|---------------------------------------|----------------|---------------------|---------------------|--------------------------------------------------|-------|
| 100% | primary | centre |  |  |  |  |  |  |
| 100% | primary | top-left |  |  |  |  |  |  |
| 100% | primary | top-right |  |  |  |  |  |  |
| 100% | primary | bottom-left |  |  |  |  |  |  |
| 100% | primary | bottom-right |  |  |  |  |  |  |
| 125% | primary | centre |  |  |  |  |  |  |
| 125% | primary | top-left |  |  |  |  |  |  |
| 125% | primary | top-right |  |  |  |  |  |  |
| 125% | primary | bottom-left |  |  |  |  |  |  |
| 125% | primary | bottom-right |  |  |  |  |  |  |
| 150% | primary | centre |  |  |  |  |  |  |
| 150% | primary | top-left |  |  |  |  |  |  |
| 150% | primary | top-right |  |  |  |  |  |  |
| 150% | primary | bottom-left |  |  |  |  |  |  |
| 150% | primary | bottom-right |  |  |  |  |  |  |
| 175% | primary | centre |  |  |  |  |  |  |
| 175% | primary | top-left |  |  |  |  |  |  |
| 175% | primary | top-right |  |  |  |  |  |  |
| 175% | primary | bottom-left |  |  |  |  |  |  |
| 175% | primary | bottom-right |  |  |  |  |  |  |
| second scale | second | centre |  |  |  |  |  |  |
| second scale | second | top-left |  |  |  |  |  |  |
| second scale | second | bottom-right |  |  |  |  |  |  |
| second scale (left) | second | centre |  |  |  |  |  |  |

Report the `outputScale` and `javafxVisualBounds` values from `DisplayProbe` for each scale. At 125%
the expected values are `1.25` and `1536x864` on this machine.

---

## 5. Results files and final checklist

Results are appended to:

| Test | File |
|------|------|
| Tabs | `spikes/results/manual-tabs.jsonl` |
| Real-key overlay | `spikes/results/manual-overlay.jsonl` |
| Send To | `spikes/results/manual-sendto.jsonl` |
| Display metrics | `spikes/results/manual-display.jsonl` |

Before you stop:

- [ ] All probes closed (`Get-Process java` shows no `TabManual` / `ManualOverlay` /
      `VerbReceiver`; do not kill an editor's Java process).
- [ ] Send To shortcut removed (`Test-Path` is `False`).
- [ ] `Ctrl+Alt+F9` released (close the probe; no process owns it).
- [ ] Explorer tabs/selection left as you want them; `spike-testdata` untouched.
- [ ] Results files exist and are non-empty.

When you report back, include:

1. The tab table and whether `candidateTabs` matched the real tab count.
2. The direct/attach/hook summaries out of 20, plus every failed trial.
3. The Send To table (connections and counts), especially whether 10 files arrived in one launch.
4. The placement table, including the 125% baseline and the second-monitor result.
5. Any command that failed and its exact error text.
