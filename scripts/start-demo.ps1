# Starts the public demo: Docker stack (demo override) -> wait for the gateway -> ngrok tunnel.
# Prerequisites: .env, deploy/ngrok/ngrok.yml (from the .example), `ngrok config add-authtoken` done once.
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
Set-Location $root

$tunnelConfig = Join-Path $root 'deploy\ngrok\ngrok.yml'
if (-not (Test-Path (Join-Path $root '.env'))) { throw '.env missing: copy .env.example and fill it in.' }
if (-not (Test-Path $tunnelConfig)) { throw 'deploy/ngrok/ngrok.yml missing: copy ngrok.yml.example and set your domain.' }
if (-not (Get-Command ngrok -ErrorAction SilentlyContinue)) { throw 'ngrok is not installed or not on PATH.' }
$domain = (Select-String -Path $tunnelConfig -Pattern '^\s*domain:\s*(\S+)').Matches[0].Groups[1].Value
if ($domain -like '*<NGROK_DOMAIN>*') { throw 'Set your static domain in deploy/ngrok/ngrok.yml.' }

$jars = Get-ChildItem -Path '*-service\target\*-SNAPSHOT.jar', 'api-gateway\target\*-SNAPSHOT.jar' -ErrorAction SilentlyContinue
if ($jars.Count -lt 5) {
  Write-Host 'Building service jars...'
  & .\mvnw.cmd -B -q package -DskipTests
  if ($LASTEXITCODE -ne 0) { throw 'Maven build failed.' }
}

Write-Host 'Starting Docker stack (demo profile)...'
docker compose -f docker-compose.yml -f deploy/docker-compose.demo.yml up -d --build
if ($LASTEXITCODE -ne 0) { throw 'docker compose failed.' }

Write-Host 'Waiting for the gateway on http://localhost:8080/readyz ...'
$deadline = (Get-Date).AddMinutes(5)
while ($true) {
  try {
    if ((Invoke-RestMethod -Uri 'http://localhost:8080/readyz' -TimeoutSec 3).status -eq 'UP') { break }
  } catch { }
  if ((Get-Date) -gt $deadline) { throw 'Gateway not healthy after 5 minutes: docker compose logs api-gateway' }
  Start-Sleep -Seconds 3
}
Write-Host 'Gateway is UP.'

# ngrok's own config (holding the authtoken) plus the tunnel definition. The token never enters this repo.
$defaultConfig = ((ngrok config check) -replace '.*at\s+', '').Trim()
$stateDir = Join-Path $root '.demo'
New-Item -ItemType Directory -Force $stateDir | Out-Null
$ngrok = Start-Process ngrok -ArgumentList @('start', 'zerosum', '--config', $defaultConfig, '--config', $tunnelConfig, '--log', (Join-Path $stateDir 'ngrok.log')) -WindowStyle Minimized -PassThru
$ngrok.Id | Set-Content (Join-Path $stateDir 'ngrok.pid')
Start-Sleep -Seconds 4
if ($ngrok.HasExited) { throw "ngrok exited: see .demo/ngrok.log" }

Write-Host ''
Write-Host "Public API:    https://$domain/api/v1/...   (health: https://$domain/readyz)"
Write-Host 'Frontend:      your Vercel URL (its /api rewrite points at the domain above)'
Write-Host 'Grafana:       http://localhost:3001 (this laptop only)'
Write-Host 'Stop with:     scripts/stop-demo.ps1'
