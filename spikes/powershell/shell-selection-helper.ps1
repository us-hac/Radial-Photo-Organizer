# Long-running selection helper: one COM object, one line per request.
# Protocol: write "select" to stdin, read one compact JSON line from stdout. "quit" exits.
$ErrorActionPreference = 'Stop'
[Console]::OutputEncoding = New-Object System.Text.UTF8Encoding($false)

Add-Type -TypeDefinition @'
using System;
using System.Text;
using System.Runtime.InteropServices;
public static class SpikeShell {
    public delegate bool EnumProc(IntPtr hWnd, IntPtr lParam);
    [DllImport("user32.dll")] public static extern IntPtr GetForegroundWindow();
    [DllImport("user32.dll")] public static extern bool EnumChildWindows(IntPtr parent, EnumProc cb, IntPtr lParam);
    [DllImport("user32.dll", CharSet = CharSet.Unicode)] public static extern int GetClassName(IntPtr h, StringBuilder s, int n);
    [DllImport("user32.dll", CharSet = CharSet.Unicode)] public static extern int GetWindowText(IntPtr h, StringBuilder s, int n);
    public static string Class(IntPtr h) { var sb = new StringBuilder(256); GetClassName(h, sb, 256); return sb.ToString(); }
    public static string Text(IntPtr h) { var sb = new StringBuilder(1024); GetWindowText(h, sb, 1024); return sb.ToString(); }
    public static string ActiveTab(IntPtr h) {
        string found = "";
        EnumChildWindows(h, delegate(IntPtr c, IntPtr l) {
            if (found.Length == 0 && Class(c) == "ShellTabWindowClass") { found = Text(c); return false; }
            return true;
        }, IntPtr.Zero);
        if (found.Length > 0) return found;
        string title = Text(h);
        int dash = title.LastIndexOf(" - ", StringComparison.Ordinal);
        return dash > 0 ? title.Substring(0, dash) : title;
    }
}
'@

function Get-LastSegment([string]$url) {
    if ([string]::IsNullOrEmpty($url)) { return '' }
    $s = $url.Replace('/', '\')
    $i = $s.LastIndexOf('\')
    $last = if ($i -ge 0) { $s.Substring($i + 1) } else { $s }
    try { return [Uri]::UnescapeDataString($last) } catch { return $last }
}

$shell = New-Object -ComObject Shell.Application
while ($true) {
    $line = [Console]::In.ReadLine()
    if ($null -eq $line) { break }
    $trim = $line.Trim()
    if ($trim -eq 'quit') { break }
    if (-not $trim.StartsWith('select')) { continue }
    $argHwnd = [int64]0
    $parts = $line.Trim().Split(' ')
    if ($parts.Count -gt 1) { [void][int64]::TryParse($parts[1], [ref]$argHwnd) }
    $sw = [System.Diagnostics.Stopwatch]::StartNew()
    $result = [ordered]@{ hwnd = 0; activeTab = ''; candidates = 0; count = 0; paths = @(); internalMs = 0; error = $null }
    try {
        $fg = if ($argHwnd -ne 0) { [IntPtr]$argHwnd } else { [SpikeShell]::GetForegroundWindow() }
        $cls = [SpikeShell]::Class($fg)
        $result.hwnd = [int64]$fg
        if ($cls -ne 'CabinetWClass' -and $cls -ne 'ExploreWClass') {
            $result.error = "foreground class is '$cls', not Explorer"
        } else {
            $active = [SpikeShell]::ActiveTab($fg)
            $result.activeTab = $active
            $cands = @()
            foreach ($w in $shell.Windows()) {
                if ([int64]$w.HWND -eq [int64]$fg) { $cands += $w }
            }
            $result.candidates = $cands.Count
            if ($cands.Count -eq 0) {
                $result.error = 'no ShellWindow matches the foreground HWND'
            } else {
                $chosen = $cands[0]
                if ($cands.Count -gt 1) {
                    $matches = @()
                    foreach ($c in $cands) {
                        $name = ''
                        try { $name = $c.LocationName } catch { }
                        if ($name -eq $active -or (Get-LastSegment $c.LocationURL) -eq $active) { $matches += $c }
                    }
                    if ($matches.Count -eq 1) { $chosen = $matches[0] }
                    elseif ($matches.Count -gt 1) { $result.error = "ambiguous active tab '$active'" }
                    else { $result.error = "could not match active tab '$active'" }
                }
                $paths = @()
                foreach ($it in $chosen.Document.SelectedItems()) { $paths += $it.Path }
                $result.count = $paths.Count
                $result.paths = $paths
            }
        }
    } catch {
        $result.error = $_.Exception.Message
    }
    $result.internalMs = [math]::Round($sw.Elapsed.TotalMilliseconds, 2)
    [Console]::Out.WriteLine(($result | ConvertTo-Json -Compress -Depth 4))
    [Console]::Out.Flush()
}
