# Builds the tiny C# launcher used by the HKCU context-menu verb prototype.
# Nothing is downloaded: this uses the csc.exe that ships with Windows/.NET Framework 4.x.
# The resulting .exe is a build output and is ignored by git (native/*.exe).
param(
    [string]$Out = (Join-Path $PSScriptRoot '..\native\VerbLauncher.exe')
)

$ErrorActionPreference = 'Stop'
$source = Join-Path $PSScriptRoot '..\native\VerbLauncher.cs'
if (-not (Test-Path $source)) {
    throw "Source not found: $source"
}

$candidates = @(
    'C:\Windows\Microsoft.NET\Framework64\v4.0.30319\csc.exe',
    'C:\Windows\Microsoft.NET\Framework\v4.0.30319\csc.exe'
)
$csc = $candidates | Where-Object { Test-Path $_ } | Select-Object -First 1
if (-not $csc) {
    throw 'csc.exe (.NET Framework 4.x) not found. Install .NET Framework 4.x or use another C# compiler.'
}

$Out = [System.IO.Path]::GetFullPath($Out)
& $csc /nologo /target:exe "/out:$Out" /reference:System.Core.dll $source
if ($LASTEXITCODE -ne 0) {
    throw "csc failed with exit code $LASTEXITCODE"
}

Write-Output "Built $Out"
Write-Output "Compiler: $csc"
