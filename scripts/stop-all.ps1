<#
.SYNOPSIS
    Stops the RouteWarden services started by start-all.ps1.

.DESCRIPTION
    Stops the Java processes on ports 8080, 8081, 8082 and 9090.
    Add -Docker to also stop the Kafka, MongoDB and Redis containers (their data is kept).
#>
param(
    [switch]$Docker
)

$root = Split-Path -Parent $PSScriptRoot

foreach ($port in 8080, 8081, 8082, 9090) {
    $connection = Get-NetTCPConnection -LocalPort $port -State Listen -ErrorAction SilentlyContinue | Select-Object -First 1
    if (-not $connection) { continue }
    $process = Get-Process -Id $connection.OwningProcess -ErrorAction SilentlyContinue
    if ($process -and $process.ProcessName -eq "java") {
        Stop-Process -Id $process.Id -Force
        Write-Host "Stopped process $($process.Id) on port $port"
    } elseif ($process) {
        Write-Host "Port $port is used by $($process.ProcessName) (not Java), leaving it alone" -ForegroundColor Yellow
    }
}

if ($Docker) {
    Push-Location $root
    try { docker compose stop | Out-Host } finally { Pop-Location }
}
