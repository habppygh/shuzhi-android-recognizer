param(
  [string]$PythonRepo = "C:\Users\946955300\Doubao\chats\2026-12-16\new-chat\shuzhi-hint-recognition-v2"
)
$ErrorActionPreference = "Stop"
$repoRoot = Split-Path -Parent $PSScriptRoot
$srcDigits = Join-Path $PythonRepo "templates\digits"
$dstDigits = Join-Path $repoRoot "android-recognizer\app\src\main\assets\templates\digits"
if (-not (Test-Path $srcDigits)) { throw "templates not found: $srcDigits" }
if (Test-Path $dstDigits) { Remove-Item $dstDigits -Recurse -Force }
New-Item -ItemType Directory -Force -Path $dstDigits | Out-Null

$files = @()
$classes = @()
Get-ChildItem $srcDigits -Directory | Sort-Object { [int]$_.Name } | ForEach-Object {
  $digit = [int]$_.Name
  $dstDir = Join-Path $dstDigits $_.Name
  New-Item -ItemType Directory -Force -Path $dstDir | Out-Null
  $n = 0
  Get-ChildItem $_.FullName -Filter "*_norm.png" | Sort-Object Name | ForEach-Object {
    $dstFile = Join-Path $dstDir $_.Name
    Copy-Item $_.FullName $dstFile -Force
    $hash = (Get-FileHash -Algorithm SHA256 -LiteralPath $dstFile).Hash.ToLower()
    $files += [ordered]@{
      digit = $digit
      name = $_.Name
      path = "templates/digits/$($_.Directory.Name)/$($_.Name)"
      sha256 = $hash
      bytes = (Get-Item -LiteralPath $dstFile).Length
    }
    $n++
  }
  if ($n -gt 0) {
    $classes += [ordered]@{ digit = $digit; count = $n }
  }
}
$manifest = [ordered]@{
  template_version = "digits-117-f03ffb4"
  scheme = "N1_h24_center"
  canvas = 32
  target = 24
  template_count = $files.Count
  classes = $classes
  files = $files
}
$manifestPath = Join-Path $dstDigits "manifest.json"
$manifest | ConvertTo-Json -Depth 6 | Set-Content -Encoding UTF8 -LiteralPath $manifestPath
Write-Output "synced templates: $($files.Count)"
Write-Output "manifest: $manifestPath"
$classes | ForEach-Object { "{0}: {1}" -f $_.digit, $_.count }