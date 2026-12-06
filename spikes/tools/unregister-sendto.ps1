# Removes only the per-user Send To shortcut created by register-sendto.ps1.
$ErrorActionPreference = 'Stop'

$sendTo = [Environment]::GetFolderPath('SendTo')
$shortcut = Join-Path $sendTo 'Radial Photo Organizer (spike).lnk'
if (Test-Path -LiteralPath $shortcut) {
    Remove-Item -LiteralPath $shortcut -Force
    Write-Output "Removed: $shortcut"
} else {
    Write-Output "Not present: $shortcut"
}
