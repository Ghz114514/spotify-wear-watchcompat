#requires -Version 7.0
# Download only the compile-time API. Never replace an existing local JAR.
$ErrorActionPreference = 'Stop'
$dest = Join-Path $PSScriptRoot 'xposed-api-82.jar'
$expected = 'F48C635F1C7469FDEC0E00AD2EA0B7A6B2F5B55065784A35B7CA3A84615E8E25'
if (Test-Path -LiteralPath $dest) {
    if ((Get-FileHash -LiteralPath $dest).Hash -ne $expected) { throw 'Unexpected existing Xposed API JAR. Check the file before retrying.' }
    Write-Output 'Xposed API 82 already verified.'
    return
}
$dir = Join-Path $PSScriptRoot 'build'
New-Item -ItemType Directory -Force -Path $dir | Out-Null
$temp = Join-Path $dir "$([guid]::NewGuid().ToString('N')).jar"
Invoke-WebRequest -Uri 'https://api.xposed.info/de/robv/android/xposed/api/82/api-82.jar' -OutFile $temp -TimeoutSec 60
if ((Get-FileHash -LiteralPath $temp).Hash -ne $expected) { throw 'Xposed API SHA-256 mismatch. Download was not installed.' }
[IO.File]::Move($temp, $dest)
Write-Output 'Xposed API 82 verified.'
