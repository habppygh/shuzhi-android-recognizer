param(
  [Parameter(Mandatory = $true, ValueFromRemainingArguments = $true)][string[]]$AdbArgs,
  [string]$Device = "emulator-5554"
)
$adb = "C:\Program Files\Netease\MuMu\nx_main\adb.exe"
& $adb -s $Device @AdbArgs
exit $LASTEXITCODE