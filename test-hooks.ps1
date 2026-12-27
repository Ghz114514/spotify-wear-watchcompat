#requires -Version 7.0
param([string]$Jbr = "$env:ProgramFiles\Android\Android Studio\jbr")
$ErrorActionPreference = 'Stop'
$tests = Join-Path $PSScriptRoot 'tests/hooks'
$out = Join-Path $tests ".classes/$([guid]::NewGuid().ToString('N'))"
New-Item -ItemType Directory -Path $out -Force | Out-Null
$source = Join-Path $PSScriptRoot 'src/dev/ghzzz/watchcompat'
$fixtures = (Get-ChildItem -LiteralPath $tests -File -Recurse -Filter '*.java').FullName
& "$Jbr\bin\javac.exe" --release 8 -encoding UTF-8 -d $out $fixtures `
    "$source/Capability.java" "$source/DexMatch.java" "$source/OutputPanel.java" "$source/WearSettings.java" `
    "$source/PhonePairing.java" "$source/CrownGesture.java" "$source/CrownPager.java"
if ($LASTEXITCODE) { throw 'Hook test compilation failed' }
& "$Jbr\bin\java.exe" -cp $out dev.ghzzz.watchcompat.HookTest
if ($LASTEXITCODE) { throw 'Hook test failed' }
& "$Jbr\bin\java.exe" -cp $out dev.ghzzz.watchcompat.CrownPagerTest
if ($LASTEXITCODE) { throw 'Crown pager test failed' }
