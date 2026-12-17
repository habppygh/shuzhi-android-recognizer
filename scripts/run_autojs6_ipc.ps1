param(
  [string]$Device = "emulator-5554",
  [string]$ImagePath = "",
  [string]$OutputJson = "",
  [switch]$NoSolve
)
$ErrorActionPreference = "Continue"
$repoRoot = Split-Path -Parent $PSScriptRoot
if (-not $ImagePath) { $ImagePath = Join-Path $repoRoot "testdata\screenshots\MuMu-20261216-083354-224.png" }
if (-not $OutputJson) { $OutputJson = Join-Path $repoRoot "android_results\autojs6_ipc_latest.json" }
$adb = "C:\Program Files\Netease\MuMu\nx_main\adb.exe"
$script = Join-Path $repoRoot "autojs6\recognize_client.js"
if (-not (Test-Path -LiteralPath $ImagePath)) { throw "image not found: $ImagePath" }

# Fixed-image regression: repo script defaults CAPTURE_FROM_SCREEN=true for in-game capture.
# Build a one-off test copy with CAPTURE_FROM_SCREEN=false so the pushed test image is not overwritten.
$testScript = Join-Path $env:TEMP "shuzhi_recognize_client_test.js"
$content = [System.IO.File]::ReadAllText($script, [System.Text.Encoding]::UTF8)
$content = $content.Replace("let CAPTURE_FROM_SCREEN = true;", "let CAPTURE_FROM_SCREEN = false;")
$content = $content.Replace("let COORDINATES_ENABLED = true;", "let COORDINATES_ENABLED = false;")
$content = $content.Replace("let OVERLAY_ENABLED = true;", "let OVERLAY_ENABLED = false;")
# S6: fixed-image regression must never click the device; force click off in the test copy.
$content = $content.Replace("let CLICK_ENABLED = true;", "let CLICK_ENABLED = false;")
# Never load panel config in fixed-image regression (config may have click_enabled=true).
$content = $content.Replace("let LOAD_CONFIG_FILE = true;", "let LOAD_CONFIG_FILE = false;")
if ($NoSolve) {
  $content = $content.Replace("let SOLVE_ENABLED = true;", "let SOLVE_ENABLED = false;")
}
[System.IO.File]::WriteAllText($testScript, $content, (New-Object System.Text.UTF8Encoding($false)))

Write-Output "1) push Auto.js test client and test image"
& $adb -s $Device push $testScript /sdcard/autojs6/recognize_client_test.js 2>&1 | Out-Null
& $adb -s $Device push $ImagePath /sdcard/Download/shuzhi/input/auto_test.png 2>&1 | Out-Null
& $adb -s $Device shell "rm -f /sdcard/Download/shuzhi/out/autojs_test_result.json" 2>&1 | Out-Null

Write-Output "2) run Auto.js 6 script via RunIntentActivity"
& $adb -s $Device shell "am start -W -a android.intent.action.VIEW -d file:///sdcard/autojs6/recognize_client_test.js -t application/x-javascript -n org.autojs.autojs6/org.autojs.autojs.external.open.RunIntentActivity" 2>&1 | Out-Null

$deadline = (Get-Date).AddSeconds(15)
$text = ""
while ((Get-Date) -lt $deadline) {
  Start-Sleep -Milliseconds 300
  $text = ((& $adb -s $Device shell "cat /sdcard/Download/shuzhi/out/autojs_test_result.json 2>/dev/null") -join "`n").Trim()
  if ($text -and $text.StartsWith("{")) { break }
}
if (-not $text -or -not $text.StartsWith("{")) {
  throw "Auto.js client result not found: /sdcard/Download/shuzhi/out/autojs_test_result.json"
}

$outDir = Split-Path -Parent $OutputJson
if ($outDir -and -not (Test-Path -LiteralPath $outDir)) { New-Item -ItemType Directory -Force -Path $outDir | Out-Null }
[System.IO.File]::WriteAllText($OutputJson, $text, (New-Object System.Text.UTF8Encoding($false)))
$j = $text | ConvertFrom-Json
$solverStatus = if ($null -ne $j.PSObject.Properties['solver'] -and $null -ne $j.solver) { $j.solver.status } else { "-" }
Write-Output ("result: status={0} N={1} solver={2} client_ms={3} apk_ms={4} row0={5} col0={6} -> {7}" -f $j.status, $j.board_size, $solverStatus, $j.client_elapsed_ms, $j.apk_elapsed_ms, $j.row_clues_text[0], $j.col_clues_text[0], $OutputJson)
if ($j.status -ne "success") { exit 1 }
if (-not $NoSolve) {
  if ($null -eq $j.PSObject.Properties['solver'] -or $null -eq $j.solver -or $j.solver.status -ne "UNIQUE") { exit 2 }
}
exit 0