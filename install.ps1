param([Parameter(Mandatory=$true)][string]$Device)
$ErrorActionPreference = 'Stop'
$sdk = if ($env:ANDROID_HOME) { $env:ANDROID_HOME } else { "$env:LOCALAPPDATA/Android/Sdk" }
& "$sdk/platform-tools/adb.exe" -s $Device install -r "$PSScriptRoot/dist/Discgolf.apk"
if ($LASTEXITCODE -ne 0) { throw 'Install failed.' }
& "$sdk/platform-tools/adb.exe" -s $Device shell am start -n dev.kalle.discgolf/.MainActivity
