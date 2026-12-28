[CmdletBinding()]
param()

$ErrorActionPreference = 'Stop'
$projectRoot = $PSScriptRoot

if (-not (Get-Command docker -ErrorAction SilentlyContinue)) {
    throw 'Docker was not found. Open Docker Desktop, then reopen PowerShell.'
}

function Test-DockerReady {
    try {
        & docker info --format '{{.ServerVersion}}' *> $null
        return $LASTEXITCODE -eq 0
    } catch {
        return $false
    }
}

if (-not (Test-DockerReady)) {
    $desktopPath = Join-Path $env:ProgramFiles 'Docker\Docker\Docker Desktop.exe'
    if (-not (Test-Path -LiteralPath $desktopPath)) {
        throw 'Open Docker Desktop and wait until it is running, then run this script again.'
    }
    Write-Host 'Starting Docker Desktop...'
    Start-Process -FilePath $desktopPath -WindowStyle Hidden
    $ready = $false
    for ($attempt = 0; $attempt -lt 60; $attempt++) {
        if (Test-DockerReady) { $ready = $true; break }
        Start-Sleep -Seconds 2
    }
    if (-not $ready) { throw 'Docker Desktop did not become ready. Check its window and try again.' }
}

$envPath = Join-Path $projectRoot '.env'
if (-not (Test-Path -LiteralPath $envPath)) {
    throw 'The project .env file is missing. Add DB_NAME, DB_USER and DB_PASSWORD for your Windows PostgreSQL database.'
}

# Read values as text, without executing the file or printing credentials.
$settings = @{}
foreach ($line in Get-Content -LiteralPath $envPath) {
    if ($line -match '^\s*(DB_NAME|DB_USER|DB_PASSWORD|DB_PORT)\s*=\s*(.*?)\s*$') {
        $key = $Matches[1]
        $value = $Matches[2]
        if ($value.Length -ge 2 -and
            (($value.StartsWith('"') -and $value.EndsWith('"')) -or
             ($value.StartsWith("'") -and $value.EndsWith("'")))) {
            $value = $value.Substring(1, $value.Length - 2)
        }
        $settings[$key] = $value
    }
}
foreach ($required in @('DB_NAME', 'DB_USER', 'DB_PASSWORD')) {
    if ([string]::IsNullOrWhiteSpace($settings[$required])) {
        throw "Set $required in the project .env file before starting DukaOps."
    }
}

$previous = @{}
$overrides = @{
    POSTGRES_DB = $settings.DB_NAME
    POSTGRES_USER = $settings.DB_USER
    POSTGRES_PASSWORD = $settings.DB_PASSWORD
    DB_PORT = '5432'
    MAIL_HEALTH_ENABLED = 'false'
}
if ($settings.DB_PORT) {
    $port = 0
    if (-not [int]::TryParse($settings.DB_PORT, [ref]$port) -or $port -lt 1 -or $port -gt 65535) {
        throw 'DB_PORT in .env must be a valid PostgreSQL port.'
    }
    $overrides.DB_PORT = [string]$port
}

Push-Location -LiteralPath $projectRoot
try {
    foreach ($name in $overrides.Keys) {
        $previous[$name] = [Environment]::GetEnvironmentVariable($name, 'Process')
        [Environment]::SetEnvironmentVariable($name, $overrides[$name], 'Process')
    }
    Write-Host 'Starting DukaOps with your Windows PostgreSQL settings...'
    & docker compose -f docker-compose.yml -f docker-compose.windows-db.yml up -d --no-deps backend frontend
    if ($LASTEXITCODE -ne 0) { throw 'DukaOps containers could not be started. Check Docker Desktop and try again.' }

    Write-Host 'Waiting for the backend...'
    $healthy = $false
    $backendDeadline = [DateTime]::UtcNow.AddMinutes(5)
    while ([DateTime]::UtcNow -lt $backendDeadline) {
        try {
            $health = Invoke-RestMethod 'http://localhost:8001/actuator/health' -TimeoutSec 2
            if ($health.status -eq 'UP') { $healthy = $true; break }
        } catch { }
        Start-Sleep -Seconds 2
    }
    if (-not $healthy) {
        throw 'The backend did not become healthy. Check: docker logs --tail 60 dukaops-backend'
    }
    $frontend = Invoke-WebRequest -UseBasicParsing 'http://localhost:5174/' -TimeoutSec 10
    if ($frontend.StatusCode -ne 200) { throw 'The frontend did not respond correctly.' }
    Write-Host 'DukaOps is ready: http://localhost:5174' -ForegroundColor Green
} finally {
    foreach ($name in $previous.Keys) {
        if ($null -eq $previous[$name]) {
            Remove-Item -LiteralPath ("Env:" + $name) -ErrorAction SilentlyContinue
        } else {
            [Environment]::SetEnvironmentVariable($name, $previous[$name], 'Process')
        }
    }
    Pop-Location
}
