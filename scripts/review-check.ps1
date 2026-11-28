param(
    [string]$BaseUrl = 'http://localhost:8082',
    [string]$Email = 'admin@inventory.local',
    [string]$Password,
    [switch]$RequireTwoInstances
)

$ErrorActionPreference = 'Stop'
if (-not $Password) {
    $securePassword = Read-Host 'Administrator password' -AsSecureString
    $Password = [System.Net.NetworkCredential]::new('', $securePassword).Password
}
$api = "$($BaseUrl.TrimEnd('/'))/api/v1"
function Assert-Condition([bool]$condition, [string]$message) {
    if (-not $condition) { throw "FAIL: $message" }
    Write-Host "PASS: $message"
}
function Status-For($uri, $headers = @{}) {
    try { (Invoke-WebRequest -Uri $uri -Headers $headers -UseBasicParsing).StatusCode }
    catch {
        if ($_.Exception.Response) { return [int]$_.Exception.Response.StatusCode }
        throw
    }
}

$ids = @()
1..12 | ForEach-Object { $ids += (Invoke-RestMethod "$api/health").data.instanceId }
$distinct = @($ids | Select-Object -Unique)
Write-Host "Backend instance IDs: $($distinct -join ', ')"
if ($RequireTwoInstances) { Assert-Condition ($distinct.Count -ge 2) 'Gateway routes to two backend instances' }
Assert-Condition ((Status-For "$api/categories") -eq 401) 'Protected resource rejects missing token'
$login = Invoke-RestMethod "$api/auth/login" -Method Post -ContentType 'application/json' -Body (@{email=$Email; password=$Password} | ConvertTo-Json)
$token = $login.data.accessToken
Assert-Condition ([bool]$token) 'Login returns a JWT'
$parts = $token.Split('.')
$first = if ($parts[2][0] -eq 'A') { 'B' } else { 'A' }
$badToken = $parts[0] + '.' + $parts[1] + '.' + $first + $parts[2].Substring(1)
Assert-Condition ((Status-For "$api/categories" @{Authorization="Bearer $badToken"}) -eq 401) 'Modified JWT is rejected'
$headers = @{Authorization="Bearer $token"}
Assert-Condition ((Status-For "$api/auth/me" $headers) -eq 200) 'Valid JWT accesses a protected endpoint'

$name = 'Review demonstration ' + [guid]::NewGuid().ToString('N').Substring(0, 8)
$created = Invoke-RestMethod "$api/categories" -Method Post -Headers $headers -ContentType 'application/json' -Body (@{name=$name; description='Review check'} | ConvertTo-Json)
$id = $created.data.id
Assert-Condition ([bool]$id) 'Create category'
try {
    $read = Invoke-RestMethod "$api/categories/$id" -Headers $headers
    Assert-Condition ($read.data.name -eq $name) 'Read category'
    $updatedName = "$name updated"
    $updated = Invoke-RestMethod "$api/categories/$id" -Method Put -Headers $headers -ContentType 'application/json' -Body (@{name=$updatedName; description='Review check'} | ConvertTo-Json)
    Assert-Condition ($updated.data.name -eq $updatedName) 'Update category'
} finally {
    $deleted = Invoke-RestMethod "$api/categories/$id" -Method Delete -Headers $headers
    Assert-Condition ($deleted.data.status -eq 'INACTIVE') 'Delete category (soft delete)'
}
