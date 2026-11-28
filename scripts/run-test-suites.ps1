param([switch]$SkipBuild)
$ErrorActionPreference = 'Stop'
Set-Location (Split-Path -Parent $PSScriptRoot)
$project = 'inventory-automated-tests'
$compose = 'compose.testing.yaml'
$backend = Join-Path (Get-Location) 'backend'
$cache = Join-Path (Get-Location) '.m2'

Write-Host 'Starting isolated test backend and PostgreSQL...'
if ($SkipBuild) { docker compose -p $project -f $compose up -d --no-build test-backend }
else { docker compose -p $project -f $compose up -d --build test-backend }
if ($LASTEXITCODE -ne 0) { throw 'Could not start isolated test services.' }

$ready = $false
for ($i = 0; $i -lt 120; $i++) {
    try {
        $health = Invoke-RestMethod 'http://127.0.0.1:18082/api/v1/health' -TimeoutSec 2
        if ($health.data.status -eq 'UP') { $ready = $true; break }
    } catch { }
    Start-Sleep -Seconds 2
}
if (-not $ready) { throw 'Test backend did not become healthy; inspect compose test-backend logs.' }

Write-Host 'Running backend unit and PostgreSQL integration tests...'
docker run --rm --network "${project}_default" `
    --mount "type=bind,source=$backend,target=/workspace" `
    --mount "type=bind,source=$cache,target=/root/.m2" `
    --workdir /workspace `
    -e RUN_INTEGRATION_TESTS=true `
    -e INTEGRATION_DB_URL=jdbc:postgresql://test-postgres:5432/inventory_test `
    maven:3.9.11-eclipse-temurin-17 mvn test
if ($LASTEXITCODE -ne 0) { throw 'Backend unit/integration tests failed.' }

$report = Join-Path $backend 'target/surefire-reports/TEST-com.rohit.inventory.integration.CategoryPersistenceIntegrationTest.xml'
if (-not (Test-Path $report)) { throw 'Integration test report is missing.' }
[xml]$suite = Get-Content -LiteralPath $report
if ([int]$suite.testsuite.tests -lt 3 -or [int]$suite.testsuite.skipped -gt 0) {
    throw 'Integration tests did not run as expected.'
}

Write-Host 'Running Postman consumer contract tests...'
postman collection run backend/postman/Inventory-API-Contract.postman_collection.json --env-var 'password=Inventory@2026' --no-report-events
if ($LASTEXITCODE -ne 0) { throw 'Postman contract tests failed.' }
Write-Host 'All test suites passed against the isolated database.'
