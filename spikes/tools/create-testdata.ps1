# Creates C:\dev\spike-testdata for Milestone 4A.
# Read-only afterwards: nothing in this script is used by the prototypes.
# All non-ASCII names are built from code points so this file stays ASCII (Windows PowerShell 5.1 safe).

$ErrorActionPreference = 'Stop'
$root = 'C:\dev\spike-testdata'
if (Test-Path $root) {
    # Only ever remove a folder this script created (marker check).
    if (Test-Path (Join-Path $root '.spike-testdata-marker')) {
        Remove-Item -LiteralPath $root -Recurse -Force
    } else {
        throw "Refusing to overwrite $root (marker file missing)."
    }
}

$imgDir = Join-Path $root 'images'
$mixedDir = Join-Path $root 'mixed'
$foldersDir = Join-Path $root 'folders'
$unicodeDir = Join-Path $root ('unicode\' + 'caf' + [char]0x00E9 + ' cr' + [char]0x00E8 + 'me')
$spacesDir = Join-Path $root 'spaces\my holiday photos'
$emptyDir = Join-Path $root 'no-selection'
$longBase = Join-Path $root 'longpath'

foreach ($d in @($root, $imgDir, $mixedDir, $foldersDir, $unicodeDir, $spacesDir, $emptyDir, $longBase)) {
    [void][System.IO.Directory]::CreateDirectory($d)
}
Set-Content -LiteralPath (Join-Path $root '.spike-testdata-marker') -Value 'spike test data' -Encoding ASCII

# One small real PNG and one real JPEG, then copies with varied names.
Add-Type -AssemblyName System.Drawing
$bmp = New-Object System.Drawing.Bitmap 64, 64
$g = [System.Drawing.Graphics]::FromImage($bmp)
$g.Clear([System.Drawing.Color]::FromArgb(40, 90, 160))
$g.FillEllipse([System.Drawing.Brushes]::Orange, 12, 12, 40, 40)
$g.Dispose()
$basePng = Join-Path $env:TEMP 'spike-base.png'
$baseJpg = Join-Path $env:TEMP 'spike-base.jpg'
$bmp.Save($basePng, [System.Drawing.Imaging.ImageFormat]::Png)
$bmp.Save($baseJpg, [System.Drawing.Imaging.ImageFormat]::Jpeg)
$bmp.Dispose()

for ($i = 1; $i -le 300; $i++) {
    Copy-Item -LiteralPath $basePng -Destination (Join-Path $imgDir ('img-{0:D3}.png' -f $i))
}
foreach ($i in 1..5) {
    Copy-Item -LiteralPath $baseJpg -Destination (Join-Path $imgDir ('photo-{0:D2}.jpg' -f $i))
}

$oddNames = @(
    'photo with spaces 01.png',
    ('caf' + [char]0x00E9 + ' cr' + [char]0x00E8 + 'me.png'),
    ([string][char]0x5199 + [char]0x771F + '.png'),
    ([string][char]0xD83D + [char]0xDE00 + ' smile.png'),
    ('ampersand & hash # (copy).png'),
    ("apostrophe's photo.png"),
    ([string][char]0x0424 + [char]0x043E + [char]0x0442 + [char]0x043E + '.png'),
    ('brackets [draft] {v2}.png'),
    ('percent 100% sure.png'),
    ('comma, semicolon; photo.png')
)
foreach ($n in $oddNames) {
    Copy-Item -LiteralPath $basePng -Destination (Join-Path $imgDir $n)
}

# Mixed folder: images plus non-images, for multi-select of mixed types.
foreach ($i in 1..20) {
    Copy-Item -LiteralPath $basePng -Destination (Join-Path $mixedDir ('mixed-{0:D2}.png' -f $i))
}
$texts = @{
    'notes.txt'          = 'spike notes'
    'readme.md'          = '# spike'
    'data.csv'           = 'a,b,c'
    'poem.rtf'           = '{\rtf1 spike}'
    'slides.pptx'        = 'not really a pptx'
    'report.pdf'         = 'not really a pdf'
    'archive.zip'        = 'not really a zip'
    'sound.mp3'          = 'not really an mp3'
    'video.mp4'          = 'not really an mp4'
    'document.docx'      = 'not really a docx'
}
foreach ($k in $texts.Keys) {
    Set-Content -LiteralPath (Join-Path $mixedDir $k) -Value $texts[$k] -Encoding ASCII
}

# Folders (including a selected-folder case).
$album = Join-Path $foldersDir 'album-one'
[void][System.IO.Directory]::CreateDirectory($album)
[void][System.IO.Directory]::CreateDirectory((Join-Path $foldersDir 'empty-folder'))
foreach ($i in 1..5) {
    Copy-Item -LiteralPath $basePng -Destination (Join-Path $album ('album-{0:D2}.png' -f $i))
}

foreach ($i in 1..4) {
    Copy-Item -LiteralPath $basePng -Destination (Join-Path $unicodeDir ('unicode-{0:D2}.png' -f $i))
}
Set-Content -LiteralPath (Join-Path $unicodeDir 'memo.txt') -Value 'unicode folder' -Encoding UTF8

foreach ($i in 1..6) {
    Copy-Item -LiteralPath $basePng -Destination (Join-Path $spacesDir ('beach {0:D2}.png' -f $i))
}

# Deep path longer than 260 characters (LongPathsEnabled=1 on this machine).
$segments = @()
for ($i = 1; $i -le 7; $i++) {
    $segments += ('long-folder-segment-{0:D2}-abcdefghijklm' -f $i)
}
$longPath = $longBase
foreach ($s in $segments) { $longPath = Join-Path $longPath $s }
$longFull = '\\?\' + $longPath
[void][System.IO.Directory]::CreateDirectory($longFull)
$deepFile = Join-Path $longPath 'deep-image.png'
[System.IO.File]::Copy(('\\?\' + $basePng), ('\\?\' + $deepFile), $true)
Set-Content -LiteralPath (Join-Path $longPath 'deep-note.txt') -Value 'deep' -Encoding ASCII

$manifest = [ordered]@{
    root             = $root
    imagesDir        = $imgDir
    mixedDir         = $mixedDir
    foldersDir       = $foldersDir
    selectedFolder   = $album
    unicodeDir       = $unicodeDir
    spacesDir        = $spacesDir
    emptyDir         = $emptyDir
    longDir          = $longPath
    longDirLength    = $longPath.Length
    longFile         = $deepFile
    imageCount       = (Get-ChildItem -LiteralPath $imgDir -File).Count
    mixedCount       = (Get-ChildItem -LiteralPath $mixedDir -File).Count
    oneDrivePictures = (Join-Path $env:USERPROFILE 'OneDrive\Pictures')
    secondDrive      = 'Y:\pictures'
    generatedUtc     = (Get-Date).ToUniversalTime().ToString('o')
}
$manifest | ConvertTo-Json | Set-Content -LiteralPath (Join-Path $root 'manifest.json') -Encoding UTF8

$manifest | ConvertTo-Json
"Long path length: $($longPath.Length)"
