param([switch]$SkipChecks)
$ErrorActionPreference = 'Stop'
if (-not $env:JAVA_HOME) {
    $localJdk = Get-ChildItem -LiteralPath 'E:/Codex/BedtimePlayer/.tools/jdk' -Directory -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($localJdk) { $env:JAVA_HOME = $localJdk.FullName }
}
if (-not $env:JAVA_HOME) { throw 'Set JAVA_HOME to JDK 21.' }
if (-not $env:GRADLE_USER_HOME -and (Test-Path 'E:/Codex/BedtimePlayer/.tools/gradle-home')) { $env:GRADLE_USER_HOME = 'E:/Codex/BedtimePlayer/.tools/gradle-home' }
New-Item -ItemType Directory -Force -Path "$PSScriptRoot/.signing", "$PSScriptRoot/dist" | Out-Null
$signingKey = Join-Path $PSScriptRoot '.signing/debug.keystore'
if (-not (Test-Path -LiteralPath $signingKey)) {
    & "$env:JAVA_HOME/bin/keytool.exe" -genkeypair -keystore $signingKey -storepass android -alias androiddebugkey -keypass android -keyalg RSA -keysize 2048 -validity 10000 -dname 'CN=Discgolf Development'
    if ($LASTEXITCODE -ne 0) { throw 'Could not create signing key.' }
}
Push-Location -LiteralPath $PSScriptRoot
try {
    $tasks = @(if ($SkipChecks) { 'assembleDebug' } else { 'testDebugUnitTest'; 'assembleDebug'; 'assembleRelease' })
    & ./gradlew.bat @tasks --no-daemon --console=plain
    if ($LASTEXITCODE -ne 0) { throw "Build failed ($LASTEXITCODE)." }
    $apk = if ($SkipChecks) { 'app/build/outputs/apk/debug/app-debug.apk' } else { 'app/build/outputs/apk/release/app-release.apk' }
    Copy-Item -LiteralPath $apk -Destination 'dist/Discgolf.apk'
    Write-Output "APK: $PSScriptRoot/dist/Discgolf.apk"
} finally { Pop-Location }
