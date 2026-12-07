# Starts the public demo: Docker stack (demo override) -> wait for the gateway -> ngrok tunnel -> check the chain.
# Everything comes from .env: NGROK_AUTHTOKEN, NGROK_DOMAIN, LOCAL_GATEWAY_URL, LOCAL_FRONTEND_URL, VERCEL_APP_URL.
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
Set-Location $root

# --- read .env (KEY=VALUE lines; comments and blanks ignored) ---
$envFile = Join-Path $root '.env'
if (-not (Test-Path $envFile)) { throw '.env missing: copy .env.example and fill it in.' }
$cfg = @{}
Get-Content $envFile | Where-Object { $_ -match '^\s*([A-Za-z_][A-Za-z0-9_]*)\s*=\s*(.*?)\s*$' } | ForEach-Object {
  $cfg[$Matches[1]] = $Matches[2].Trim('"').Trim("'")
}
function Get-Setting([string]$name, [string]$default) {
  $value = $cfg[$name]
  if ([string]::IsNullOrWhiteSpace($value)) { return $default }
  return $value
}
$token = Get-Setting 'NGROK_AUTHTOKEN' ''
$domain = (Get-Setting 'NGROK_DOMAIN' '') -replace '^https?://', '' -replace '/+$', ''
$gatewayUrl = (Get-Setting 'LOCAL_GATEWAY_URL' 'http://localhost:8080').TrimEnd('/')
$frontendUrl = (Get-Setting 'LOCAL_FRONTEND_URL' 'http://localhost:3000').TrimEnd('/')
$vercelUrl = (Get-Setting 'VERCEL_APP_URL' '').TrimEnd('/')
if (-not $token) { throw 'Set NGROK_AUTHTOKEN in .env (ngrok dashboard -> Your Authtoken).' }
if (-not $domain) { throw 'Set NGROK_DOMAIN in .env (ngrok dashboard -> Domains), e.g. your-name.ngrok-free.app' }
if (-not (Get-Command ngrok -ErrorAction SilentlyContinue)) { throw 'ngrok is not installed or not on PATH.' }

# --- keep frontend/vercel.json pointing at NGROK_DOMAIN (Vercel can't read .env) ---
$vercelJson = Join-Path $root 'frontend\vercel.json'
$current = Get-Content $vercelJson -Raw
$updated = $current -replace 'https://[^/"]+/api/:path\*', "https://$domain/api/:path*"
if ($updated -ne $current) {
  [IO.File]::WriteAllText($vercelJson, $updated)
  Write-Warning "frontend/vercel.json now points at $domain. Commit and push it so Vercel redeploys:"
  Write-Warning "  git add frontend/vercel.json; git commit -m 'Point Vercel rewrite at ngrok domain'; git push"
}

# --- stack ---
Write-Host 'Starting Docker stack (demo profile)...'
docker compose -f docker-compose.yml -f deploy/docker-compose.demo.yml up -d --build
if ($LASTEXITCODE -ne 0) { throw 'docker compose failed.' }

Write-Host "Waiting for the gateway on $gatewayUrl/readyz ..."
$deadline = (Get-Date).AddMinutes(5)
while ($true) {
  try { if ((Invoke-RestMethod -Uri "$gatewayUrl/readyz" -TimeoutSec 3).status -eq 'UP') { break } } catch { }
  if ((Get-Date) -gt $deadline) { throw 'Gateway not healthy after 5 minutes: docker compose logs api-gateway' }
  Start-Sleep -Seconds 3
}
Write-Host 'Gateway is UP.'

# --- tunnel: the token is handed to the ngrok process only, via its environment ---
$stateDir = Join-Path $root '.demo'
New-Item -ItemType Directory -Force $stateDir | Out-Null
$env:NGROK_AUTHTOKEN = $token
$upstream = ([Uri]$gatewayUrl).Port
$ngrok = Start-Process ngrok -ArgumentList @('http', "$upstream", '--url', "https://$domain", '--log', (Join-Path $stateDir 'ngrok.log')) -WindowStyle Minimized -PassThru
Remove-Item Env:NGROK_AUTHTOKEN
$ngrok.Id | Set-Content (Join-Path $stateDir 'ngrok.pid')

# --- verify the public chain: tunnel, then Vercel rewrite (expects 401 = reached the gateway, no token) ---
$headers = @{ 'ngrok-skip-browser-warning' = 'true' }
$deadline = (Get-Date).AddSeconds(30)
while ($true) {
  if ($ngrok.HasExited) { throw 'ngrok exited: see .demo/ngrok.log' }
  try { if ((Invoke-RestMethod -Uri "https://$domain/readyz" -Headers $headers -TimeoutSec 5).status -eq 'UP') { break } } catch { }
  if ((Get-Date) -gt $deadline) { throw "Tunnel not answering at https://$domain/readyz: see .demo/ngrok.log" }
  Start-Sleep -Seconds 2
}
Write-Host "Tunnel OK: https://$domain"
if ($vercelUrl) {
  try {
    Invoke-WebRequest -Uri "$vercelUrl/api/v1/accounts" -Headers $headers -TimeoutSec 10 -UseBasicParsing | Out-Null
    Write-Warning "Vercel /api answered without auth: check frontend/vercel.json"
  } catch {
    $code = $_.Exception.Response.StatusCode.value__
    if ($code -eq 401) { Write-Host "Vercel rewrite OK: $vercelUrl/api -> tunnel -> gateway" }
    else { Write-Warning "Vercel /api returned $code. Is frontend/vercel.json committed with this domain and deployed?" }
  }
}

Write-Host ''
Write-Host "Demo app:      $(if ($vercelUrl) { $vercelUrl } else { '(set VERCEL_APP_URL in .env)' })"
Write-Host "Public API:    https://$domain/api/v1/..."
Write-Host "Local app:     $frontendUrl (start with: docker compose --profile local-ui up -d frontend)"
Write-Host "Local API:     $gatewayUrl"
Write-Host 'Grafana:       http://localhost:3001 (this laptop only)'
Write-Host 'Stop with:     scripts/stop-demo.ps1'
