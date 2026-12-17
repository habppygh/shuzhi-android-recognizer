param(
  [string]$Task = "assembleDebug",
  [switch]$Install
)
$ErrorActionPreference = "Stop"
$repoRoot = Split-Path -Parent $PSScriptRoot
$toolRoot = "C:\Users\946955300\shuzhi-android-toolchain"
$env:JAVA_HOME = Join-Path $toolRoot "jdk"
$env:ANDROID_HOME = Join-Path $toolRoot "android-sdk"
$env:ANDROID_SDK_ROOT = $env:ANDROID_HOME
$env:Path = "$env:JAVA_HOME\bin;$env:ANDROID_HOME\platform-tools;$env:Path"
$proj = Join-Path $repoRoot "android-recognizer"
Push-Location $proj
try {
  & (Join-Path $toolRoot "gradle\bin\gradle.bat") $Task --console=plain
  if ($LASTEXITCODE -ne 0) { throw "gradle $Task failed ($LASTEXITCODE)" }
  $apk = Join-Path $proj "app\build\outputs\apk\debug\app-debug.apk"
  if (Test-Path $apk) {
    Write-Output "APK: $apk ($([math]::Round((Get-Item $apk).Length/1MB,2)) MB)"
  }
} finally {
  Pop-Location
}