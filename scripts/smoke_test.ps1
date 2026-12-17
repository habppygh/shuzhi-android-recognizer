param(
  [string]$Device = "emulator-5554",
  [string]$Image = "",
  [string]$RequestId = "smoke-1"
)
$ErrorActionPreference = "Stop"
$repoRoot = Split-Path -Parent $PSScriptRoot
$adb = "C:\Program Files\Netease\MuMu\nx_main\adb.exe"
$apk = Join-Path $repoRoot "android-recognizer\app\build\outputs\apk\debug\app-debug.apk"
if (-not $Image) { $Image = Join-Path $repoRoot "testdata\screenshots\MuMu-20261216-083354-224.png" }
if (-not (Test-Path $apk)) { throw "APK not found: $apk; run scripts\build.ps1 first" }
$pkg = "com.habppygh.shuzhi.recognizer"

Write-Output "1) install APK"
& $adb -s $Device install -r $apk | Select-Object -Last 1
Write-Output "2) prepare shared dirs + push input"
& $adb -s $Device shell "mkdir -p /sdcard/Download/shuzhi/input /sdcard/Download/shuzhi/results"
& $adb -s $Device push $Image /sdcard/Download/shuzhi/input/smoke.png | Select-Object -Last 1
Write-Output "3) grant permissions (best effort)"
& $adb -s $Device shell "pm grant $pkg android.permission.READ_EXTERNAL_STORAGE" 2>&1 | Out-Null
& $adb -s $Device shell "cmd appops set $pkg MANAGE_EXTERNAL_STORAGE allow" 2>&1 | Out-Null
& $adb -s $Device logcat -c
Write-Output "4) launch ACTION_RECOGNIZE"
& $adb -s $Device shell "am start -W -a $pkg.ACTION_RECOGNIZE -n $pkg/.MainActivity --es request_id $RequestId --es image_path /sdcard/Download/shuzhi/input/smoke.png --es output_path /sdcard/Download/shuzhi/results/smoke.json --ez debug_mode true" 2>&1 | Select-Object -Last 6
Start-Sleep -Seconds 2
Write-Output "5) result"
& $adb -s $Device shell "cat /sdcard/Download/shuzhi/results/smoke.json" 2>&1
Write-Output "6) logcat ShuzhiSmoke"
& $adb -s $Device logcat -d -s ShuzhiSmoke:* AndroidRuntime:E 2>&1 | Select-Object -Last 15