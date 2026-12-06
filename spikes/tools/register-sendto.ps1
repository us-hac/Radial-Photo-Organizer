# Creates a per-user Send To shortcut for the launcher prototype.
# It only writes one .lnk in the current user's Send To folder.
$ErrorActionPreference = 'Stop'

$launcher = Join-Path $PSScriptRoot '..\native\VerbLauncher.exe'
if (-not (Test-Path $launcher)) {
    throw "Build the launcher first: powershell -ExecutionPolicy Bypass -File tools\build-verblauncher.ps1"
}
$launcher = (Resolve-Path $launcher).Path
$nativeDir = Split-Path $launcher -Parent
$sendTo = [Environment]::GetFolderPath('SendTo')
$shortcut = Join-Path $sendTo 'Radial Photo Organizer (spike).lnk'

$ws = New-Object -ComObject WScript.Shell
$sc = $ws.CreateShortcut($shortcut)
$sc.TargetPath = $launcher
$sc.WorkingDirectory = $nativeDir
$sc.IconLocation = "$launcher,0"
$sc.Description = 'Send selected files to Radial Photo Organizer (spike)'
$sc.Save()

Write-Output "Created: $shortcut"
Write-Output "Target:  $launcher"
Write-Output "Remove with: powershell -ExecutionPolicy Bypass -File tools\unregister-sendto.ps1"
