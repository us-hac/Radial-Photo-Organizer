param(
    [ValidateSet('Single', 'Document', 'Player')]
    [string]$MultiSelectModel = 'Single'
)

$ErrorActionPreference = 'Stop'
$launcher = Join-Path $PSScriptRoot '..\native\VerbLauncher.exe'
if (-not (Test-Path $launcher)) {
    throw "Build the launcher first: powershell -ExecutionPolicy Bypass -File tools\build-verblauncher.ps1"
}
$launcher = (Resolve-Path $launcher).Path
$command = '"' + $launcher + '" "%1"'

foreach ($base in @('*', 'Directory')) {
    $key = [Microsoft.Win32.Registry]::CurrentUser.CreateSubKey("Software\Classes\$base\shell\RadialSpike")
    $key.SetValue('', 'RadialSpike (send to organizer)')
    $key.SetValue('MultiSelectModel', $MultiSelectModel)
    $cmd = $key.CreateSubKey('command')
    $cmd.SetValue('', $command)
    $cmd.Close()
    $key.Close()
}

Write-Output "Registered HKCU verb 'RadialSpike' (MultiSelectModel=$MultiSelectModel)"
Write-Output "Command: $command"
Write-Output "Remove with: powershell -ExecutionPolicy Bypass -File tools\unregister-verb.ps1"
