#requires -Version 7.0
param([string]$Analysis="$PSScriptRoot\samples", [string]$Apk,
      [string]$Jbr="$env:ProgramFiles\Android\Android Studio\jbr",
      [string]$Sdk="$env:USERPROFILE\AppData\Local\Android\Sdk")
$ErrorActionPreference = 'Stop'
if (!$Apk -and !(Test-Path -LiteralPath "$Analysis\apkm\base.apk")) {
    throw 'Supply -Apk for one local APK or -Analysis for the optional 9.1.78.2208 fixtures. Run ./test-hooks.ps1 for standalone tests.'
}
$run = Join-Path $PSScriptRoot "build/test-$([guid]::NewGuid().ToString('N'))"
New-Item -ItemType Directory -Path $run -Force | Out-Null
$src = "$PSScriptRoot/src/dev/ghzzz/watchcompat"
& "$Jbr\bin\javac.exe" -encoding UTF-8 -d $run "$src/DexMatch.java" "$src/MappingCache.java" "$PSScriptRoot/tests/ScanTest.java"
if ($LASTEXITCODE) { throw "Test compilation failed" }
if ($Apk) {
    $dump = & "$Sdk\build-tools\36.1.0\aapt2.exe" dump resources $Apk |
        Select-String 'resource (0x[0-9a-f]+) string/(download_settings|audio_quality_settings|connect_headphones_button|about_title)\s*$'
    if ($LASTEXITCODE) { throw 'Cannot read APK resources' }
    $ids = ($dump | ForEach-Object { $_.Matches[0].Groups[1].Value }) -join ','
    if (!$ids) { $ids = '0' }
    & "$Jbr\bin\java.exe" -cp $run dev.ghzzz.watchcompat.ScanTest $Apk $ids
} else {
    $version = ([xml](Get-Content -Raw -LiteralPath "$PSScriptRoot/AndroidManifest.xml")).manifest.versionName
    & "$Jbr\bin\java.exe" -cp $run dev.ghzzz.watchcompat.ScanTest $Analysis "$PSScriptRoot/dist/WatchCompat-Spotify-LSPosed-v$version.apk" $run
}
if ($LASTEXITCODE) { throw "Scanner test failed" }
