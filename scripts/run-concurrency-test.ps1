param(
    [int]$Inventory = 10,
    [int]$Concurrency = 50,
    [int]$IdempotencyConcurrency = 20,
    [string]$BaseUrl = 'http://localhost:8080'
)

$ErrorActionPreference = 'Stop'

function Invoke-Json($method, $uri, $body = $null, $headers = @{}) {
    if ($null -eq $body) {
        return Invoke-RestMethod -Method $method -Uri ($BaseUrl + $uri) -Headers $headers
    }
    return Invoke-RestMethod -Method $method -Uri ($BaseUrl + $uri) -Headers $headers `
        -ContentType 'application/json' -Body ($body | ConvertTo-Json -Depth 8)
}

function New-TestUser {
    $username = 'perf_' + [guid]::NewGuid().ToString('N').Substring(0, 12)
    $password = 'Perf!20261012'
    Invoke-Json POST '/api/auth/register' @{ username = $username; password = $password; nickname = 'Performance' } | Out-Null
    $login = Invoke-Json POST '/api/auth/login' @{ username = $username; password = $password }
    return $login.data.token
}

Write-Output "This script expects a dedicated test product and does not delete test orders."
Write-Output "For database stock setup/restore, use product id 23 and restore its original stock after the run."

$tokens = @()
1..$Concurrency | ForEach-Object { $tokens += New-TestUser }
$parallelStart = Get-Date
$results = 1..$Concurrency | ForEach-Object -Parallel {
    $allTokens = $using:tokens
    $token = $allTokens[$_ - 1]
    $base = $using:BaseUrl
    try {
        $headers = @{ Authorization = 'Bearer ' + $token }
        Invoke-RestMethod -Method Post -Uri ($base + '/api/cart') -Headers $headers `
            -ContentType 'application/json' -Body (@{ productId = 23; quantity = 1 } | ConvertTo-Json) | Out-Null
        $key = 'perf-' + $_ + '-' + [guid]::NewGuid().ToString('N')
        $order = Invoke-RestMethod -Method Post -Uri ($base + '/api/order/checkout') `
            -Headers ($headers + @{ 'Idempotency-Key' = $key }) -ContentType 'application/json'
        [pscustomobject]@{ Success = ($order.code -eq 200); OrderNo = [string]$order.data.orderNo; Error = '' }
    } catch {
        [pscustomobject]@{ Success = $false; OrderNo = ''; Error = $_.Exception.Message }
    }
} -ThrottleLimit $Concurrency

$parallelMs = ((Get-Date) - $parallelStart).TotalMilliseconds
Write-Output "Inventory concurrency=$Concurrency success=$(@($results | Where-Object Success).Count) uniqueOrders=$(@($results | Where-Object Success | Select-Object -ExpandProperty OrderNo -Unique).Count) durationMs=$([math]::Round($parallelMs, 0))"

$token = New-TestUser
$headers = @{ Authorization = 'Bearer ' + $token }
Invoke-Json POST '/api/cart' @{ productId = 22; quantity = 1 } $headers | Out-Null
$idempotencyKey = 'same-' + [guid]::NewGuid().ToString('N')
$idemStart = Get-Date
$idemResults = 1..$IdempotencyConcurrency | ForEach-Object -Parallel {
    $base = $using:BaseUrl
    try {
        $order = Invoke-RestMethod -Method Post -Uri ($base + '/api/order/checkout') `
            -Headers @{ Authorization = 'Bearer ' + $using:token; 'Idempotency-Key' = $using:idempotencyKey } `
            -ContentType 'application/json'
        [string]$order.data.orderNo
    } catch { '' }
} -ThrottleLimit $IdempotencyConcurrency
$idemMs = ((Get-Date) - $idemStart).TotalMilliseconds
Write-Output "Idempotency concurrency=$IdempotencyConcurrency success=$(@($idemResults | Where-Object { $_ }).Count) uniqueOrders=$(@($idemResults | Where-Object { $_ } | Select-Object -Unique).Count) durationMs=$([math]::Round($idemMs, 0))"
