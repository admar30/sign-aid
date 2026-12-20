# Stop just the Sign Aid background preview started in this workspace.
$ErrorActionPreference = "Stop"
$record = Join-Path (Split-Path -Parent $PSScriptRoot) ".local/review.pid"
if (!(Test-Path -LiteralPath $record)) { throw "No background preview recorded. Use Ctrl+C for a foreground server." }
$previewId = [int](Get-Content -LiteralPath $record -Raw)
$process = Get-CimInstance Win32_Process -Filter "ProcessId=$previewId"
$listener = Get-NetTCPConnection -State Listen -LocalAddress "127.0.0.1" -LocalPort 18765 -ErrorAction SilentlyContinue
if ($process.Name -ne "python.exe" -or $process.CommandLine -notmatch 'review/server\.py serve$' -or
    $listener.OwningProcess -ne $previewId) {
    throw "No matching background review server. No process stopped."
}
Stop-Process -Id $previewId
