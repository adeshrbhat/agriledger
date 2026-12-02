param([switch]$UseTestcontainers, [switch]$EndToEnd)
$ErrorActionPreference = 'Stop'
. "$PSScriptRoot/env.ps1"
$root = Split-Path -Parent $PSScriptRoot
if ($UseTestcontainers) { $env:AGRILEDGER_TESTCONTAINERS = 'true' }
Push-Location $root
try {
    Push-Location backend
    try { .\mvnw.cmd -B -ntp verify; Assert-AgriCommand } finally { Pop-Location }
    Push-Location analytics-service
    try { & '.venv/Scripts/python.exe' -m pytest -q; Assert-AgriCommand } finally { Pop-Location }
    Push-Location frontend
    try {
        npm.cmd test
        Assert-AgriCommand
        npm.cmd run build
        Assert-AgriCommand
        if ($EndToEnd) {
            Import-AgriEnvironment (Join-Path $root '.env')
            if (!$env:E2E_URL) { $env:E2E_URL = "http://127.0.0.1:$env:FRONTEND_PORT" }
            npm.cmd run e2e
            Assert-AgriCommand
        }
    } finally { Pop-Location }
} finally { Pop-Location }
