#requires -Version 7.0
param(
    [string]$Sdk = "$env:USERPROFILE\AppData\Local\Android\Sdk",
    [string]$Jbr = "$env:ProgramFiles\Android\Android Studio\jbr"
)
$ErrorActionPreference = 'Stop'
function Invoke-BuildTool([string]$Tool) {
    & $Tool @args
    if ($LASTEXITCODE -ne 0) { throw "$Tool failed ($LASTEXITCODE)" }
}

$tools = "$Sdk\build-tools\36.1.0"
$android = "$Sdk\platforms\android-34\android.jar"
$java = "$Jbr\bin\java.exe"
$api = "$PSScriptRoot\xposed-api-82.jar"
if (!(Test-Path -LiteralPath $api)) { throw 'Run ./get-api.ps1 or provide xposed-api-82.jar at the repository root.' }
if ((Get-FileHash -LiteralPath $api).Hash -ne 'F48C635F1C7469FDEC0E00AD2EA0B7A6B2F5B55065784A35B7CA3A84615E8E25') {
    throw 'Unexpected Xposed API 82 JAR'
}
$run = "$PSScriptRoot\build\$([guid]::NewGuid().ToString('N'))"
$signing = "$PSScriptRoot\signing"
$dist = "$PSScriptRoot\dist"
New-Item -ItemType Directory -Force -Path "$run\classes","$run\dex",$signing,$dist | Out-Null

$sources = (Get-ChildItem -LiteralPath "$PSScriptRoot\src" -Recurse -File -Filter *.java).FullName
Invoke-BuildTool "$Jbr\bin\javac.exe" --release 8 -encoding UTF-8 -classpath "$android;$api" -d "$run\classes" $sources
$classes = (Get-ChildItem -LiteralPath "$run\classes" -Recurse -File -Filter *.class).FullName
Invoke-BuildTool $java -cp "$tools\lib\d8.jar" com.android.tools.r8.D8 --lib $android --classpath $api `
    --min-api 28 --output "$run\dex" $classes
$dex = "$run\dex\classes.dex"
if (@(Get-ChildItem -LiteralPath "$run\dex" -Filter *.dex).Count -ne 1) { throw 'Expected one DEX' }
$defs = (Invoke-BuildTool "$tools\dexdump.exe" $dex) -cmatch 'Class descriptor'
if (($defs -cmatch 'Lde/robv/android/xposed/') -or !($defs -cmatch "Ldev/ghzzz/watchcompat/Entry;'") -or
    !($defs -cmatch "Lcom/google/wear/input/WearHapticFeedbackConstants;'")) { throw 'Unexpected DEX contents' }

$raw = "$run\raw.apk"
Invoke-BuildTool "$tools\aapt2.exe" compile --dir "$PSScriptRoot\res" -o "$run\res.zip"
Invoke-BuildTool "$tools\aapt2.exe" link -I $android --manifest "$PSScriptRoot\AndroidManifest.xml" `
    -A "$PSScriptRoot\assets" -o $raw "$run\res.zip"
$zip = [IO.Compression.ZipFile]::Open($raw, [IO.Compression.ZipArchiveMode]::Update)
try {
    [IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip, $dex, 'classes.dex') | Out-Null
} finally { $zip.Dispose() }
Invoke-BuildTool "$tools\zipalign.exe" -P 16 4 $raw "$run\aligned.apk"

# The password never appears on a command line. Never replace existing credentials.
$key = "$signing\module.p12"
$pass = "$signing\module.pass"
if ((Test-Path -LiteralPath $key) -ne (Test-Path -LiteralPath $pass)) { throw 'Incomplete signing pair. Restore signing/ from backup.' }
if (!(Test-Path -LiteralPath $key)) {
    $bytes = [byte[]]::new(32)
    $rng = [Security.Cryptography.RandomNumberGenerator]::Create()
    try { $rng.GetBytes($bytes) } finally { $rng.Dispose() }
    $writer = [IO.File]::Open($pass, [IO.FileMode]::CreateNew, [IO.FileAccess]::Write)
    try {
        $secret = [Text.Encoding]::ASCII.GetBytes([Convert]::ToBase64String($bytes))
        $writer.Write($secret, 0, $secret.Length)
    } finally { $writer.Dispose() }
    $newKey = "$signing\$([guid]::NewGuid()).p12"
    Invoke-BuildTool "$Jbr\bin\keytool.exe" -genkeypair -noprompt -storetype PKCS12 -keystore $newKey `
        '-storepass:file' $pass -alias watchcompat -keyalg RSA -keysize 3072 -validity 10000 -dname 'CN=WatchCompat Module'
    [IO.File]::Move($newKey, $key)
}
$apk = "$run\module.apk"
$signer = "$tools\lib\apksigner.jar"
Invoke-BuildTool $java -jar $signer sign --ks $key --ks-key-alias watchcompat --ks-pass "file:$pass" `
    --v4-signing-enabled false --out $apk "$run\aligned.apk"
Invoke-BuildTool $java -jar $signer verify --verbose --print-certs $apk
Invoke-BuildTool "$tools\zipalign.exe" -c -P 16 4 $apk
$manifest = Invoke-BuildTool "$tools\aapt.exe" dump xmltree $apk AndroidManifest.xml
if (($manifest -match 'E: (uses-permission|permission)') -or !($manifest -cmatch 'package="dev\.ghzzz\.watchcompat\.spotify"') -or
    !($manifest -cmatch '"xposedmodule"') -or !($manifest -cmatch '"xposedscope"')) { throw 'Unexpected module manifest' }
$zip = [IO.Compression.ZipFile]::OpenRead($apk)
try {
    $reader = [IO.StreamReader]::new($zip.GetEntry('assets/xposed_init').Open())
    try {
        if ($reader.ReadToEnd().Trim() -cne 'dev.ghzzz.watchcompat.Entry') { throw 'Wrong Xposed entry point' }
    } finally { $reader.Dispose() }
    $stream = $zip.GetEntry('classes.dex').Open()
    try {
        if ((Get-FileHash -InputStream $stream).Hash -ne (Get-FileHash -LiteralPath $dex).Hash) { throw 'DEX changed' }
    } finally { $stream.Dispose() }
} finally { $zip.Dispose() }
$version = ([xml](Get-Content -Raw -LiteralPath "$PSScriptRoot/AndroidManifest.xml")).manifest.versionName
$output = "$dist\WatchCompat-Spotify-LSPosed-v$version.apk"
if (Test-Path -LiteralPath $output) { [IO.File]::Replace($apk, $output, "$run\previous.apk") }
else { [IO.File]::Move($apk, $output) }
Get-FileHash -LiteralPath $output | Format-List
