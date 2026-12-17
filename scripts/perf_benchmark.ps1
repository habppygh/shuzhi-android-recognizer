param(
  [string]$Device = "emulator-5554",
  [string]$OutJson = ""
)
$ErrorActionPreference = "Continue"
$repoRoot = Split-Path -Parent $PSScriptRoot
if (-not $OutJson) { $OutJson = Join-Path $repoRoot "android_results\perf_benchmark.json" }
$adb = "C:\Program Files\Netease\MuMu\nx_main\adb.exe"
$apk = Join-Path $repoRoot "android-recognizer\app\build\outputs\apk\debug\app-debug.apk"
$pkg = "com.habppygh.shuzhi.recognizer"
$img10 = Join-Path $repoRoot "testdata\screenshots\10MuMu-20261216-094514-750.png"
$img15 = Join-Path $repoRoot "testdata\screenshots\MuMu-20261216-083354-224.png"

Write-Output "1) install APK and push input images"
& $adb -s $Device install -r $apk 2>&1 | Out-Null
& $adb -s $Device shell "mkdir -p /sdcard/Download/shuzhi/input /sdcard/Download/shuzhi/out; pm grant $pkg android.permission.READ_EXTERNAL_STORAGE; cmd appops set $pkg MANAGE_EXTERNAL_STORAGE allow" 2>&1 | Out-Null
& $adb -s $Device push $img10 /sdcard/Download/shuzhi/input/perf_10.png 2>&1 | Out-Null
& $adb -s $Device push $img15 /sdcard/Download/shuzhi/input/perf_15.png 2>&1 | Out-Null

function Invoke-Case {
  param([string]$CaseName, [string]$RemoteImage, [bool]$Cold, [int]$Iteration)
  $outRemote = "/sdcard/Download/shuzhi/out/perf_${CaseName}_${Iteration}.json"
  $local = Join-Path $env:TEMP ("perf_" + $CaseName + "_" + $Iteration + ".json")
  if (Test-Path -LiteralPath $local) { Remove-Item -LiteralPath $local -Force }
  if ($Cold) {
    & $adb -s $Device shell "am force-stop $pkg" 2>&1 | Out-Null
    Start-Sleep -Milliseconds 500
  }
  & $adb -s $Device shell "rm -f $outRemote" 2>&1 | Out-Null
  $sw = [System.Diagnostics.Stopwatch]::StartNew()
  $amOut = (& $adb -s $Device shell "am start -W -a $pkg.ACTION_RECOGNIZE -n $pkg/.MainActivity --es request_id perf-$CaseName-$Iteration --es image_path $RemoteImage --es output_path $outRemote --ez debug_mode false" 2>&1) -join "`n"
  $pulled = $false
  $deadline = (Get-Date).AddSeconds(15)
  while ((Get-Date) -lt $deadline) {
    & $adb -s $Device pull $outRemote $local 2>&1 | Out-Null
    if ((Test-Path -LiteralPath $local) -and ((Get-Item -LiteralPath $local).Length -gt 50)) { $pulled = $true; break }
    Start-Sleep -Milliseconds 50
  }
  $wall = $sw.ElapsedMilliseconds
  if (-not $pulled) { throw "perf case output not produced: $CaseName #$Iteration" }
  $j = Get-Content -LiteralPath $local -Raw | ConvertFrom-Json
  $wait = if ($amOut -match 'WaitTime:\s*(\d+)') { [int]$Matches[1] } else { $null }
  $total = if ($amOut -match 'TotalTime:\s*(\d+)') { [int]$Matches[1] } else { $null }
  $amStatus = if ($amOut -match 'Status:\s*(\w+)') { $Matches[1] } else { $null }

  $pidv = ((& $adb -s $Device shell "pidof $pkg" 2>&1) -join "`n").Trim()
  $vmHwm = $null
  $vmRss = $null
  if ($pidv -match '^\d+') {
    $st = ((& $adb -s $Device shell "cat /proc/$pidv/status" 2>&1) -join "`n")
    if ($st -match 'VmHWM:\s*(\d+)') { $vmHwm = [int]$Matches[1] }
    if ($st -match 'VmRSS:\s*(\d+)') { $vmRss = [int]$Matches[1] }
  }
  $mem = ((& $adb -s $Device shell "dumpsys meminfo $pkg" 2>&1) -join "`n")
  $pss = $null
  if ($mem -match 'TOTAL PSS:\s*(\d+)') { $pss = [int]$Matches[1] }

  return [ordered]@{
    case = $CaseName
    iteration = $Iteration
    cold = $Cold
    status = $j.status
    board_size = $j.board_size
    algorithm_version = $j.algorithm_version
    am_status = $amStatus
    am_wait_time_ms = $wait
    am_total_time_ms = $total
    wall_ms = $wall
    apk_elapsed_ms = $j.elapsed_ms
    template_cache_hit = $j.template_cache_hit
    template_load_ms = $j.template_load_ms
    template_decode_ms = $j.template_decode_ms
    template_load_count = $j.template_load_count
    vm_hwm_kb = $vmHwm
    vm_rss_kb = $vmRss
    total_pss_kb = $pss
    warnings = @($j.warnings)
    error = $j.error
  }
}

$results = @()
Write-Output "2) 10x10 cold + 3 warm runs"
$results += Invoke-Case -CaseName "10x10" -RemoteImage "/sdcard/Download/shuzhi/input/perf_10.png" -Cold $true -Iteration 1
foreach ($i in 2..4) {
  $results += Invoke-Case -CaseName "10x10" -RemoteImage "/sdcard/Download/shuzhi/input/perf_10.png" -Cold $false -Iteration $i
}
Write-Output "3) 15x15 cold + 3 warm runs"
$results += Invoke-Case -CaseName "15x15" -RemoteImage "/sdcard/Download/shuzhi/input/perf_15.png" -Cold $true -Iteration 1
foreach ($i in 2..4) {
  $results += Invoke-Case -CaseName "15x15" -RemoteImage "/sdcard/Download/shuzhi/input/perf_15.png" -Cold $false -Iteration $i
}

$outDir = Split-Path -Parent $OutJson
if ($outDir -and -not (Test-Path -LiteralPath $outDir)) { New-Item -ItemType Directory -Force -Path $outDir | Out-Null }
[System.IO.File]::WriteAllText($OutJson, ($results | ConvertTo-Json -Depth 6), (New-Object System.Text.UTF8Encoding($false)))
foreach ($r in $results) {
  Write-Output ("{0} #{1} cold={2} status={3} N={4} wall={5}ms apk={6}ms amW={7}ms cacheHit={8} tplLoad={9}ms decode={10}ms loadCount={11} hwm={12}kB rss={13}kB pss={14}kB" -f `
    $r.case, $r.iteration, $r.cold, $r.status, $r.board_size, $r.wall_ms, $r.apk_elapsed_ms, $r.am_wait_time_ms, $r.template_cache_hit, $r.template_load_ms, $r.template_decode_ms, $r.template_load_count, $r.vm_hwm_kb, $r.vm_rss_kb, $r.total_pss_kb)
}
Write-Output "saved: $OutJson"