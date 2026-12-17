param(
  [string]$Device = "emulator-5554",
  [string]$OutDir = "",
  [switch]$Compare
)
$ErrorActionPreference = "Continue"
$repoRoot = Split-Path -Parent $PSScriptRoot
if (-not $OutDir) { $OutDir = Join-Path $repoRoot "android_results" }
$adb = "C:\Program Files\Netease\MuMu\nx_main\adb.exe"
$apk = Join-Path $repoRoot "android-recognizer\app\build\outputs\apk\debug\app-debug.apk"
$goldenDir = Join-Path $repoRoot "baseline\golden"
$shotDir = Join-Path $repoRoot "testdata\screenshots"
$pkg = "com.habppygh.shuzhi.recognizer"
New-Item -ItemType Directory -Force -Path $OutDir | Out-Null

Write-Output "1) install APK"
& $adb -s $Device install -r $apk 2>$null | Select-Object -Last 1
& $adb -s $Device shell "mkdir -p /sdcard/Download/shuzhi/input /sdcard/Download/shuzhi/out" 2>$null | Out-Null
& $adb -s $Device shell "pm grant $pkg android.permission.READ_EXTERNAL_STORAGE; cmd appops set $pkg MANAGE_EXTERNAL_STORAGE allow" 2>$null | Out-Null

$rows = ([System.IO.File]::ReadAllText((Join-Path $goldenDir "summary.json"), [System.Text.Encoding]::UTF8) | ConvertFrom-Json).rows
$index = @()
$i = 0
foreach ($row in $rows) {
  $i++
  $case = "case_{0:D2}" -f $i
  $file = $row.file
  $src = Join-Path $shotDir $file
  if (-not (Test-Path -LiteralPath $src)) { throw "screenshot not found: $src" }
  $remoteIn = "/sdcard/Download/shuzhi/input/$case.png"
  $remoteOut = "/sdcard/Download/shuzhi/out/$case.json"
  & $adb -s $Device push $src $remoteIn 2>$null | Out-Null
  & $adb -s $Device shell "rm -f $remoteOut" 2>$null | Out-Null
  & $adb -s $Device shell "am start -W -a $pkg.ACTION_RECOGNIZE -n $pkg/.MainActivity --es request_id $case --es image_path $remoteIn --es output_path $remoteOut --ez debug_mode true" 2>$null | Out-Null
  $localOut = Join-Path $OutDir "$case.json"
  if (Test-Path -LiteralPath $localOut) { Remove-Item -LiteralPath $localOut -Force }
  $pulled = $false
  for ($try = 0; $try -lt 10 -and -not $pulled; $try++) {
    Start-Sleep -Milliseconds 600
    & $adb -s $Device pull $remoteOut $localOut 2>$null | Out-Null
    if ((Test-Path -LiteralPath $localOut) -and ((Get-Item -LiteralPath $localOut).Length -gt 100)) { $pulled = $true }
  }
  if (-not $pulled) {
    Write-Output "[FAIL-PULL] $case $file"
    & $adb -s $Device logcat -d -s ShuzhiRecognizer:* AndroidRuntime:E 2>$null | Select-Object -Last 8
  } else {
    try {
      $j = Get-Content -LiteralPath $localOut -Raw | ConvertFrom-Json
      Write-Output ("[{0}] {1} {2} status={3} N={4} elapsed={5}ms" -f $i, $case, $file, $j.status, $j.board_size, $j.elapsed_ms)
    } catch {
      Write-Output ("[{0}] {1} {2} JSON-PARSE-FAIL: {3}" -f $i, $case, $file, $_.Exception.Message)
    }
  }
  $index += [ordered]@{ case = $case; file = $file }
}
$jsonText = $index | ConvertTo-Json -Depth 4
[System.IO.File]::WriteAllText((Join-Path $OutDir "index.json"), $jsonText, (New-Object System.Text.UTF8Encoding($false)))

if ($Compare) {
  & python (Join-Path $repoRoot "reference_py\compare_android.py") --android-dir $OutDir
  exit $LASTEXITCODE
}
exit 0