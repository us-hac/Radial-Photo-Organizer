$ErrorActionPreference = 'Stop'

foreach ($base in @('*', 'Directory')) {
    $path = "Software\Classes\$base\shell\RadialSpike"
    try {
        [Microsoft.Win32.Registry]::CurrentUser.DeleteSubKeyTree($path, $false)
        Write-Output "Removed HKCU\$path"
    } catch [System.ArgumentException] {
        Write-Output "Not present: HKCU\$path"
    }
}

$sendTo = [Environment]::GetFolderPath('SendTo')
$shortcut = Join-Path $sendTo 'Radial Photo Organizer (spike).lnk'
if (Test-Path $shortcut) {
    Remove-Item $shortcut -Force
    Write-Output "Removed $shortcut"
}
