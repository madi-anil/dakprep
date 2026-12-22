# Idempotent local dev startup for DakPrep (Windows PowerShell 5.1+)
# Starts: Docker Postgres (dakprep-postgres), Spring Boot backend JAR (127.0.0.1:8080), Vite frontend (5173).
# Loads .env into the current process WITHOUT printing secret values.
[CmdletBinding()]
param(
    [switch]$SkipDocker,
    [switch]$SkipFrontend,
    [int]$HealthTimeoutSeconds = 60
)

$ErrorActionPreference = 'Stop'

$ScriptDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$RepoRoot = Split-Path -Parent $ScriptDir
$RuntimeDir = Join-Path $RepoRoot '.runtime'
$EnvFile = Join-Path $RepoRoot '.env'
$BackendJar = Join-Path $RepoRoot 'backend\target\dakprep-backend-0.1.0-SNAPSHOT.jar'
$FrontendDir = Join-Path $RepoRoot 'frontend'

if (-not (Test-Path $RuntimeDir)) {
    New-Item -ItemType Directory -Path $RuntimeDir -Force | Out-Null
}

function Load-DotEnv([string]$Path) {
    if (-not (Test-Path $Path)) {
        Write-Host "[dev-up] WARNING: .env not found at $Path" -ForegroundColor Yellow
        return
    }
    $count = 0
    foreach ($line in [System.IO.File]::ReadAllLines($Path, [System.Text.UTF8Encoding]::new($false))) {
        $trimmed = $line.Trim()
        if ([string]::IsNullOrWhiteSpace($trimmed) -or $trimmed.StartsWith('#')) {
            continue
        }
        $eqIdx = $trimmed.IndexOf('=')
        if ($eqIdx -lt 1) {
            continue
        }
        $key = $trimmed.Substring(0, $eqIdx).Trim()
        $val = $trimmed.Substring($eqIdx + 1).Trim()
        if ($val.Length -ge 2) {
            if (($val.StartsWith('"') -and $val.EndsWith('"')) -or ($val.StartsWith("'") -and $val.EndsWith("'"))) {
                $val = $val.Substring(1, $val.Length - 2)
            }
        }
        if ($key -match '^[A-Za-z_][A-Za-z0-9_]*$') {
            [System.Environment]::SetEnvironmentVariable($key, $val, 'Process')
            $count++
        }
    }
    Write-Host "[dev-up] Loaded $count variables from .env (values hidden)."
}

function Test-TcpPort([string]$HostName, [int]$Port) {
    $client = New-Object System.Net.Sockets.TcpClient
    try {
        $iar = $client.BeginConnect($HostName, $Port, $null, $null)
        if ($iar.AsyncWaitHandle.WaitOne(400, $false)) {
            $client.EndConnect($iar)
            return $true
        }
        return $false
    } catch {
        return $false
    } finally {
        $client.Close()
    }
}

function Read-PidFile([string]$Path) {
    if (-not (Test-Path $Path)) { return $null }
    $raw = (Get-Content -Path $Path -Raw -ErrorAction SilentlyContinue)
    if ($null -eq $raw) { return $null }
    $pidVal = 0
    if ([int]::TryParse($raw.Trim(), [ref]$pidVal)) {
        $proc = Get-Process -Id $pidVal -ErrorAction SilentlyContinue
        if ($proc) { return $proc }
    }
    return $null
}

Set-Location $RepoRoot
Load-DotEnv $EnvFile

# 1. Start PostgreSQL (pgvector) via Docker Compose
if (-not $SkipDocker) {
    if (Test-TcpPort '127.0.0.1' 5432) {
        Write-Host "[dev-up] Port 5432 already listening; skipping docker compose start."
    } else {
        Write-Host "[dev-up] Starting dakprep-postgres via docker compose..."
        docker compose up -d postgres
        if ($LASTEXITCODE -ne 0) {
            throw "docker compose up -d postgres failed with exit code $LASTEXITCODE"
        }
        $pgReady = $false
        for ($i = 0; $i -lt 30; $i++) {
            if (Test-TcpPort '127.0.0.1' 5432) {
                $pgReady = $true
                break
            }
            Start-Sleep -Seconds 1
        }
        if (-not $pgReady) {
            throw "PostgreSQL did not start listening on 127.0.0.1:5432 within 30s"
        }
    }
}

# 2. Start Spring Boot backend JAR on 127.0.0.1:8080
$BackendPidFile = Join-Path $RuntimeDir 'backend.pid'
$BackendOutLog = Join-Path $RuntimeDir 'backend.out.log'
$BackendErrLog = Join-Path $RuntimeDir 'backend.err.log'
$ExistingBackend = Read-PidFile $BackendPidFile

if ($ExistingBackend) {
    Write-Host "[dev-up] Backend already running (PID $($ExistingBackend.Id))."
} elseif (Test-TcpPort '127.0.0.1' 8080) {
    Write-Host "[dev-up] Port 8080 already in use by another process; refusing to start duplicate backend." -ForegroundColor Yellow
} else {
    if (-not (Test-Path $BackendJar)) {
        throw "Backend JAR not found at $BackendJar. Run: mvn -f backend/pom.xml package"
    }
    Write-Host "[dev-up] Starting backend JAR on 127.0.0.1:8080..."
    $javaProc = Start-Process -FilePath 'java' `
        -ArgumentList @('-jar', $BackendJar, '--server.address=127.0.0.1', '--server.port=8080') `
        -WorkingDirectory $RepoRoot `
        -RedirectStandardOutput $BackendOutLog `
        -RedirectStandardError $BackendErrLog `
        -WindowStyle Hidden `
        -PassThru
    Set-Content -Path $BackendPidFile -Value $javaProc.Id -NoNewline
    Write-Host "[dev-up] Backend started (PID $($javaProc.Id)). Logs: .runtime\backend.*.log"
}

# Poll /api/health
$healthOk = $false
$deadline = (Get-Date).AddSeconds($HealthTimeoutSeconds)
Write-Host "[dev-up] Polling http://127.0.0.1:8080/api/health (timeout ${HealthTimeoutSeconds}s)..."
while ((Get-Date) -lt $deadline) {
    try {
        $resp = Invoke-RestMethod -Uri 'http://127.0.0.1:8080/api/health' -TimeoutSec 3 -ErrorAction Stop
        Write-Host ("[dev-up] /api/health => status={0}, db={1}, pgvector={2}, provider={3}, chat={4}, embed={5}/{6} ({7}d), keyConfigured={8}" -f `
            $resp.status, $resp.database.status, $resp.pgvector.status, $resp.aiProvider, `
            $resp.chatModel, $resp.embeddingModel, $resp.embeddingModelVersion, `
            $resp.embeddingDimensions, $resp.geminiKeyConfigured)
        $healthOk = $true
        break
    } catch {
        Start-Sleep -Seconds 2
    }
}
if (-not $healthOk) {
    Write-Host "[dev-up] ERROR: /api/health did not respond within ${HealthTimeoutSeconds}s. Check .runtime\backend.out.log / backend.err.log." -ForegroundColor Red
    exit 1
}

# 3. Start Vite frontend dev server on 5173
if (-not $SkipFrontend) {
    $FrontendPidFile = Join-Path $RuntimeDir 'frontend.pid'
    $FrontendOutLog = Join-Path $RuntimeDir 'frontend.out.log'
    $FrontendErrLog = Join-Path $RuntimeDir 'frontend.err.log'
    $ExistingFrontend = Read-PidFile $FrontendPidFile

    if ($ExistingFrontend) {
        Write-Host "[dev-up] Frontend already running (PID $($ExistingFrontend.Id))."
    } elseif (Test-TcpPort '127.0.0.1' 5173) {
        Write-Host "[dev-up] Port 5173 already in use by another process; skipping frontend launch." -ForegroundColor Yellow
    } else {
        Write-Host "[dev-up] Starting Vite dev server on http://127.0.0.1:5173..."
        $viteProc = Start-Process -FilePath 'cmd.exe' `
            -ArgumentList @('/c', 'npm', 'run', 'dev', '--', '--host', '127.0.0.1', '--port', '5173') `
            -WorkingDirectory $FrontendDir `
            -RedirectStandardOutput $FrontendOutLog `
            -RedirectStandardError $FrontendErrLog `
            -WindowStyle Hidden `
            -PassThru
        Set-Content -Path $FrontendPidFile -Value $viteProc.Id -NoNewline
        Write-Host "[dev-up] Frontend started (PID $($viteProc.Id)). Logs: .runtime\frontend.*.log"
    }
}

Write-Host "[dev-up] Done. Backend: http://127.0.0.1:8080  Frontend: http://127.0.0.1:5173"
