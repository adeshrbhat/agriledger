param([ValidateSet('Compose','Backend','Analytics','Frontend')][string]$Component = 'Compose')
$ErrorActionPreference = 'Stop'
. "$PSScriptRoot/env.ps1"
$root = Split-Path -Parent $PSScriptRoot
Push-Location -LiteralPath $root
try {
    Import-AgriEnvironment (Join-Path $root '.env')
    switch ($Component) {
        'Compose' { docker compose up --build; Assert-AgriCommand }
        'Backend' {
            if ($env:ANALYTICS_PORT -and !$env:ANALYTICS_URL) { $env:ANALYTICS_URL = "http://127.0.0.1:$env:ANALYTICS_PORT" }
            if ($env:FRONTEND_PORT -and !$env:CORS_ORIGINS) { $env:CORS_ORIGINS = "http://127.0.0.1:$env:FRONTEND_PORT,http://localhost:$env:FRONTEND_PORT" }
            Push-Location backend
            try { .\mvnw.cmd -ntp spring-boot:run; Assert-AgriCommand } finally { Pop-Location }
        }
        'Analytics' {
            $port = if ($env:ANALYTICS_PORT) { $env:ANALYTICS_PORT } else { '5000' }
            Push-Location analytics-service
            try {
                & '.venv/Scripts/waitress-serve.exe' "--listen=127.0.0.1:$port" --call app:create_app
                Assert-AgriCommand
            } finally { Pop-Location }
        }
        'Frontend' {
            if ($env:BACKEND_PORT) { $env:BACKEND_URL = "http://127.0.0.1:$env:BACKEND_PORT" }
            $port = if ($env:FRONTEND_PORT) { $env:FRONTEND_PORT } else { '5173' }
            Push-Location frontend
            try { npm.cmd run dev -- --port $port --strictPort; Assert-AgriCommand } finally { Pop-Location }
        }
    }
} finally { Pop-Location }
