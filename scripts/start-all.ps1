<#
.SYNOPSIS
    Starts the whole RouteWarden platform on this machine.

.DESCRIPTION
    1. Starts Kafka, MongoDB and RouteWarden's own Redis (port 6380) in Docker.
    2. Optionally builds the React admin console and the three services (-Build).
    3. Starts api-management-service (8081), smart-gateway-service (8080),
       analytics-service (8082) and the demo backend (9090), waiting for each to be healthy.

    Logs go to the "logs" folder. Stop everything with scripts\stop-all.ps1.

.EXAMPLE
    powershell -ExecutionPolicy Bypass -File scripts\start-all.ps1 -Build
#>
param(
    [switch]$Build,
    [switch]$NoDemoBackend,
    [string]$JavaHeap = "256m"
)

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
$logs = Join-Path $root "logs"
New-Item -ItemType Directory -Force $logs | Out-Null
$pidFile = Join-Path $logs "pids.txt"

function Find-Java21 {
    $candidates = @()
    if ($env:ROUTEWARDEN_JAVA_HOME) { $candidates += $env:ROUTEWARDEN_JAVA_HOME }
    if ($env:JAVA_HOME) { $candidates += $env:JAVA_HOME }
    $candidates += Get-ChildItem "C:\Program Files\Java" -Directory -Filter "jdk-2*" -ErrorAction SilentlyContinue |
        Sort-Object Name -Descending | ForEach-Object { $_.FullName }
    foreach ($candidate in $candidates) {
        $exe = Join-Path $candidate "bin\java.exe"
        if (-not (Test-Path $exe)) { continue }
        $version = (& cmd /c "`"$exe`" -version 2>&1" | Select-Object -First 1)
        if ($version -match '"(\d+)') { if ([int]$Matches[1] -ge 21) { return $candidate } }
    }
    throw "Java 21 or newer was not found. Install it or set ROUTEWARDEN_JAVA_HOME."
}

function Test-PortInUse([int]$port) {
    return [bool](Get-NetTCPConnection -LocalPort $port -State Listen -ErrorAction SilentlyContinue)
}

function Wait-Healthy([string]$name, [string]$url, [string]$log, [int]$timeoutSeconds = 150) {
    $deadline = (Get-Date).AddSeconds($timeoutSeconds)
    while ((Get-Date) -lt $deadline) {
        try {
            $response = Invoke-WebRequest -UseBasicParsing $url -TimeoutSec 3
            if ($response.StatusCode -eq 200) { Write-Host "  $name is UP ($url)" -ForegroundColor Green; return }
        } catch { }
        if ((Test-Path $log) -and (Select-String -Path $log -Pattern "APPLICATION FAILED TO START|insufficient memory" -Quiet)) {
            throw "$name failed to start. See $log"
        }
        Start-Sleep -Seconds 2
    }
    throw "$name did not become healthy within $timeoutSeconds seconds. See $log"
}

$javaHome = Find-Java21
$java = Join-Path $javaHome "bin\java.exe"
Write-Host "Using Java at $javaHome"

# --- 1. Infrastructure --------------------------------------------------------
Write-Host "Starting Kafka, MongoDB and Redis (Docker)..."
$services = @("kafka", "mongodb", "redis")
Push-Location $root
try { docker compose up -d @services | Out-Host } finally { Pop-Location }
if ($LASTEXITCODE -ne 0) { throw "docker compose failed. Is Docker Desktop running?" }

# --- 2. Build -----------------------------------------------------------------
$apps = @(
    @{ Name = "api-management-service"; Port = 8081 },
    @{ Name = "smart-gateway-service";  Port = 8080 },
    @{ Name = "analytics-service";      Port = 8082 }
)

if ($Build) {
    Write-Host "Building the React admin console (admin-ui)..."
    Push-Location (Join-Path $root "admin-ui")
    try {
        if (-not (Test-Path "node_modules")) {
            if (Test-Path "package-lock.json") { & npm ci --no-audit --no-fund } else { & npm install --no-audit --no-fund }
            if ($LASTEXITCODE -ne 0) { throw "npm install failed. Is Node.js installed?" }
        }
        & npm run build
        if ($LASTEXITCODE -ne 0) { throw "Building admin-ui failed" }
    } finally { Pop-Location }

    $env:JAVA_HOME = $javaHome
    foreach ($app in $apps) {
        Write-Host "Building $($app.Name)..."
        Push-Location (Join-Path $root $app.Name)
        try {
            & mvn -B -q -DskipTests package
            if ($LASTEXITCODE -ne 0) { throw "Build of $($app.Name) failed" }
        } finally { Pop-Location }
    }
}

# --- 3. Start services, one at a time -----------------------------------------
"" | Set-Content $pidFile
foreach ($app in $apps) {
    if (Test-PortInUse $app.Port) {
        Write-Host "  $($app.Name): port $($app.Port) already in use, skipping (already running?)" -ForegroundColor Yellow
        continue
    }
    $dir = Join-Path $root $app.Name
    $jar = Join-Path $dir "target\$($app.Name)-0.0.1-SNAPSHOT.jar"
    if (-not (Test-Path $jar)) { throw "$jar not found. Run again with -Build." }

    $log = Join-Path $logs "$($app.Name).log"
    Write-Host "Starting $($app.Name)..."
    $process = Start-Process -FilePath $java -WorkingDirectory $dir -WindowStyle Hidden -PassThru `
        -ArgumentList "-Xms64m", "-Xmx$JavaHeap", "-XX:+UseSerialGC", "-jar", "`"$jar`"" `
        -RedirectStandardOutput $log -RedirectStandardError "$log.err"
    Add-Content $pidFile "$($process.Id) $($app.Name)"
    Wait-Healthy $app.Name "http://localhost:$($app.Port)/health" $log
}

if (-not $NoDemoBackend -and -not (Test-PortInUse 9090)) {
    $log = Join-Path $logs "demo-backend.log"
    $process = Start-Process -FilePath $java -WorkingDirectory $root -WindowStyle Hidden -PassThru `
        -ArgumentList "-Xmx64m", "demo-backend\DemoBackend.java", "9090" `
        -RedirectStandardOutput $log -RedirectStandardError "$log.err"
    Add-Content $pidFile "$($process.Id) demo-backend"
    Wait-Healthy "demo-backend" "http://localhost:9090/health" $log 60
}

Write-Host ""
Write-Host "RouteWarden is running:" -ForegroundColor Green
Write-Host "  Admin UI + management API  http://localhost:8081   (platform-admin / platform123)"
Write-Host "  Gateway                    http://localhost:8080"
Write-Host "  Analytics API              http://localhost:8082"
Write-Host "  Demo backend               http://localhost:9090"
Write-Host "Logs: $logs     Stop: scripts\stop-all.ps1"
