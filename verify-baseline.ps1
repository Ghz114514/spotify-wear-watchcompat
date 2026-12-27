# Read-only regression check for the original 9.1.78.2208 reference sample.
param(
    [string]$Analysis = "$PSScriptRoot\samples",
    [string]$Tools = "$env:USERPROFILE\AppData\Local\Android\Sdk\build-tools\36.1.0"
)
$ErrorActionPreference = 'Stop'
$apk = Join-Path $Analysis 'apkm\base.apk'
if (!(Test-Path -LiteralPath $apk)) { throw 'Supply the optional 9.1.78.2208 fixtures using -Analysis. See README.' }
$package = & "$Tools\aapt.exe" dump badging $apk
if ($LASTEXITCODE -or $package[0] -cnotmatch "^package: name='com\.spotify\.music' versionCode='145505380' versionName='9\.1\.78\.2208'") {
    throw 'Wrong Spotify baseline'
}
$manifest = & "$Tools\aapt.exe" dump xmltree $apk AndroidManifest.xml
if ($LASTEXITCODE -or !($manifest -cmatch 'android:name\(.*\)="com\.spotify\.app\.wear\.WearApplication"')) {
    throw 'WearApplication missing'
}

# Windows dexdump cannot mmap the compressed entries. Check the cache byte-for-byte first.
$zip = [IO.Compression.ZipFile]::OpenRead($apk)
try {
    $paths = foreach ($name in 'classes.dex','classes2.dex') {
        $file = Join-Path $Analysis "dex_apk_static\$name"
        $stream = $zip.GetEntry($name).Open()
        try {
            if ((Get-FileHash -InputStream $stream).Hash -ne (Get-FileHash -LiteralPath $file).Hash) {
                throw "DEX cache differs from APK: $name"
            }
        } finally { $stream.Dispose() }
        $file
    }
} finally { $zip.Dispose() }

# Keep every method boundary so a call in an unrelated method cannot satisfy a check.
$filter = '\|\[[0-9a-f]+\] |Lee/c;\.d:|Lsb/b;\.k:|Lku/c0;\.c:|WearHapticFeedbackConstants;|Lc/l;\.h:|Lc20/i1;\.a:I|Class descriptor|#0 +: .Lsb/b;'
$lines = foreach ($file in $paths) {
    & "$Tools\dexdump.exe" -d $file | rg.exe -a $filter
    if ($LASTEXITCODE) { throw "Failed to disassemble $file" }
}
$dex = $lines -join [Environment]::NewLine
function Confirm-DexSymbol([string]$symbol) {
    if (!$dex.Contains("] $symbol")) { throw "Missing method $symbol" }
}
function Confirm-DexCall([string]$caller, [string]$callee) {
    if ($dex -cnotmatch ("\] " + [regex]::Escape($caller) + "[^\r\n]*\r?\n(?:[^\r\n|]*\|[0-9a-f]+:[^\r\n]*\r?\n)*[^\r\n|]*\|[0-9a-f]+: invoke-[^\r\n]*" + [regex]::Escape($callee))) {
        throw "Missing call $caller -> $callee"
    }
}
Confirm-DexSymbol 'com.spotify.app.wear.WearApplication.attachBaseContext:(Landroid/content/Context;)V'
$query = 'd:(Ljava/lang/String;ILf90/c;)Ljava/lang/Object;'
Confirm-DexSymbol "ee.c.$query"
foreach ($caller in 'g20.g0.l:', 'a9.w.invokeSuspend:') {
    Confirm-DexCall $caller "Lee/c;.$query"
    Confirm-DexCall $caller 'Lsb/b;.k:()Ljava/util/Set;'
}
Confirm-DexSymbol 'tb.g.<init>:(Ljava/lang/String;Ljava/util/ArrayList;)V'
Confirm-DexSymbol 'tb.g.k:()Ljava/util/Set;'
if ($dex -cnotmatch "Class descriptor +: 'Ltb/g;'\s+#0 +: 'Lsb/b;'") { throw 'Wrong capability interface' }
foreach ($name in 'getScrollTick', 'getScrollItemFocus', 'getScrollLimit') {
    Confirm-DexCall 'o7.g.<init>:()V' ("Lcom/google/wear/input/WearHapticFeedbackConstants;.$name" + ':()I')
}
Confirm-DexSymbol 'c.l.b:(ILg/a;Ljava/lang/Object;)V'
Confirm-DexSymbol 'f.i.a:(IILandroid/content/Intent;)Z'
if (!$dex.Contains('Lc/l;.h:Lc/n;') -or !$dex.Contains('Lc20/i1;.a:I')) { throw 'Missing launcher fields' }
foreach ($caller in 'q10.a.a:', 'c20.i1.a:') {
    Confirm-DexCall $caller 'Lku/c0;.c:(Landroid/content/Context;Z)Landroid/content/Intent;'
}
Write-Output 'PASS Spotify Wear 145505380: manifest, both DEX files, capability, haptics, output picker'
