param([switch]$Native)
$ErrorActionPreference = 'Stop'
. "$PSScriptRoot/env.ps1"
$root = Split-Path -Parent $PSScriptRoot
Push-Location -LiteralPath $root
try {
    if (!(Test-Path -LiteralPath '.env')) {
        function New-Secret {
            $bytes = New-Object byte[] 32
            $random = [Security.Cryptography.RandomNumberGenerator]::Create()
            try { $random.GetBytes($bytes) } finally { $random.Dispose() }
            return [Convert]::ToBase64String($bytes).TrimEnd('=').Replace('+','-').Replace('/','_')
        }
        Get-Content .env.example | ForEach-Object {
            if ($_ -match '^(DB_PASSWORD|JWT_SECRET|ANALYTICS_KEY|OWNER_PASSWORD|SUPERVISOR_PASSWORD)=$') {
                "$($Matches[1])=$(New-Secret)"
            } else { $_ }
        } | Set-Content -Encoding Ascii .env
        Write-Host 'Created .env with local credentials. Open it privately to find the bootstrap passwords.'
    }
    if ($Native) {
        Push-Location frontend
        try { npm.cmd ci; Assert-AgriCommand } finally { Pop-Location }
        Push-Location analytics-service
        try {
            python -m venv .venv
            Assert-AgriCommand
            & '.venv/Scripts/python.exe' -m pip install -r requirements.txt
            Assert-AgriCommand
        } finally { Pop-Location }
        Push-Location backend
        try { .\mvnw.cmd -B -ntp -DskipTests package; Assert-AgriCommand } finally { Pop-Location }
    }
} finally { Pop-Location }
