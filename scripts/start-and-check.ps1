param(
    [string]$ProjectName = 'sy8env'
)

$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
Set-Location $projectRoot

Write-Host 'Checking Docker Engine...'
docker version --format 'client={{.Client.Version}} server={{.Server.Version}}'

Write-Host 'Starting ecommerce shopping assistant services...'
docker compose -p $ProjectName up -d mysql mongodb redis rabbitmq backend frontend prometheus grafana

Write-Host 'Waiting for HTTP endpoints...'
for ($i = 0; $i -lt 30; $i++) {
    try {
        $health = Invoke-WebRequest 'http://localhost:8080/actuator/health' -UseBasicParsing
        $front = Invoke-WebRequest 'http://localhost:5173/' -UseBasicParsing
        if ($health.StatusCode -eq 200 -and $front.StatusCode -eq 200) { break }
    } catch {
        Start-Sleep -Seconds 2
    }
}

if ($health.StatusCode -ne 200) { throw 'Backend health check failed.' }
if ($front.StatusCode -ne 200) { throw 'Frontend check failed.' }

$prom = Invoke-WebRequest 'http://localhost:8080/actuator/prometheus' -UseBasicParsing
if ($prom.StatusCode -ne 200) { throw 'Backend Prometheus endpoint failed.' }

docker compose -p $ProjectName ps
Write-Host "Frontend: http://localhost:5173/"
Write-Host "Backend health: http://localhost:8080/actuator/health"
Write-Host "Prometheus: http://localhost:9090/"
Write-Host "Grafana: http://localhost:3000/"
Write-Host 'No account, order, payment, cancellation, or AI side-effect operation was executed.'
