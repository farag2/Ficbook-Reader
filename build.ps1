# Builds FicReader: release APK -> Desktop, then cleans the build cache.
# Usage: powershell -ExecutionPolicy Bypass -File .\build.ps1
$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot

$env:JAVA_HOME = "$env:USERPROFILE\AndroidTools\jdk21"
# Short TEMP: with a long path the JDK cannot open a loopback socket.
$tmp = "$env:USERPROFILE\AndroidTools\tmp"
New-Item -ItemType Directory -Force $tmp | Out-Null
$env:TEMP = $tmp; $env:TMP = $tmp

# SDK: from local.properties or ANDROID_HOME, otherwise from the folder Android Studio installs it to.
if (-not (Test-Path local.properties) -and -not $env:ANDROID_HOME) {
    $env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
    if (-not (Test-Path $env:ANDROID_HOME)) {
        throw "Android SDK not found. Set its path in local.properties (sdk.dir=...) or in ANDROID_HOME."
    }
}

& .\gradlew.bat assembleRelease --no-daemon
if ($LASTEXITCODE -ne 0) { throw "Build failed (exit code $LASTEXITCODE)" }

$version = (Select-String -Path app\build.gradle.kts -Pattern 'versionName = "([^"]+)"').Matches[0].Groups[1].Value
$desktop = [Environment]::GetFolderPath('Desktop')
$target = Join-Path $desktop "FicReader-$version.apk"
Copy-Item app\build\outputs\apk\release\app-release.apk $target -Force
Write-Host "APK: $target"

# Clean the build cache (Gradle dependencies and the SDK are kept, otherwise everything is downloaded again).
& .\gradlew.bat clean --no-daemon -q
foreach ($p in @('.gradle\configuration-cache', '.kotlin', 'build', 'app\build',
                 "$env:USERPROFILE\.gradle\caches\build-cache-1")) {
    if (Test-Path $p) { Remove-Item -Recurse -Force $p }
}
Get-ChildItem $tmp -Force -ErrorAction SilentlyContinue | Remove-Item -Recurse -Force -ErrorAction SilentlyContinue
Write-Host "Build cache cleaned."
