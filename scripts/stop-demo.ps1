# Stops the ngrok tunnel and the demo stack. Data volumes are kept.
$root = Split-Path -Parent $PSScriptRoot
Set-Location $root
$pidFile = Join-Path $root '.demo\ngrok.pid'
if (Test-Path $pidFile) {
  Stop-Process -Id (Get-Content $pidFile) -ErrorAction SilentlyContinue
  Remove-Item $pidFile
  Write-Host 'ngrok stopped.'
}
docker compose -f docker-compose.yml -f deploy/docker-compose.demo.yml stop
Write-Host 'Demo stack stopped (data kept; `docker compose down -v` deletes it).'
