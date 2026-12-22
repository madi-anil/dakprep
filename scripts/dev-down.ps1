# Idempotent local dev shutdown for DakPrep (Windows PowerShell 5.1+)
[CmdletBinding()]
param(
    [switch]$StopDocker
)

$ErrorActionPreference = 'Stop'

$ScriptDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$RepoRoot = Split-Path -Parent $ScriptDir
$RuntimeDir = Join-Path $RepoRoot '.runtime'

function Stop-TrackedProcess([string]$Name, [string]$PidFile) {
    if (-not (Test-Path $PidFile)) {
        Write-Host "[dev-down] $Name not tracked (no PID file)."
        return
    }
    $raw = Get-Content -Path $PidFile -Raw -ErrorAction SilentlyContinue
    $pidVal = 0
    if ($null -ne $raw -and [int]::TryParse($raw.Trim(), [ref]$pidVal)) {
        $proc = Get-Process -Id $pidVal -ErrorAction SilentlyContinue
        if ($proc) {
            Write-Host "[dev-down] Stopping $Name process tree (PID $pidVal)..."
            cmd.exe /c "taskkill /PID $pidVal /T /F" | Out-Null
        } else {
            Write-Host "[dev-down] $Name PID $pidVal already stopped."
        }
    }
    Remove-Item -LiteralPath $PidFile -Force -ErrorAction SilentlyContinue
}

Stop-TrackedProcess 'frontend' (Join-Path $RuntimeDir 'frontend.pid')
Stop-TrackedProcess 'backend' (Join-Path $RuntimeDir 'backend.pid')

if ($StopDocker) {
    Write-Host "[dev-down] Stopping dakprep-postgres container..."
    Set-Location $RepoRoot
    docker compose stop postgres
    if ($LASTEXITCODE -ne 0) {
        Write-Host "[dev-down] WARNING: docker compose stop postgres exited with $LASTEXITCODE" -ForegroundColor Yellow
    }
} else {
    Write-Host "[dev-down] Leaving dakprep-postgres running (pass -StopDocker to stop it)."
}

Write-Host "[dev-down] Done."
