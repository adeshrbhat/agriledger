$ErrorActionPreference = 'Stop'
. "$PSScriptRoot/env.ps1"
Add-Type -AssemblyName System.IO.Compression
Add-Type -AssemblyName System.IO.Compression.FileSystem

$root = Split-Path -Parent $PSScriptRoot
$output = Join-Path $root '.local/windows'
$source = Join-Path $PSScriptRoot 'windows/AgriLedger.cs'
$desktopScript = Join-Path $PSScriptRoot 'windows/desktop.ps1'
$compiler = Join-Path $env:WINDIR 'Microsoft.NET/Framework/v4.0.30319/csc.exe'
if (!(Test-Path -LiteralPath $compiler)) { throw 'The Windows .NET Framework C# compiler is required.' }
[void][IO.Directory]::CreateDirectory($output)

$archivePath = Join-Path $output 'app.zip'
$launcher = Join-Path $output 'AgriLedger.exe'
$installer = Join-Path $output 'AgriLedger-Setup.exe'
Push-Location -LiteralPath $root
try {
    $files = git ls-files --cached --others --exclude-standard --deduplicate -- .env.example docker-compose.yml LICENSE backend frontend analytics-service scripts/setup.ps1 scripts/env.ps1
    Assert-AgriCommand
    if (!$files -or !(Test-Path -LiteralPath '.env.example')) { throw 'Project source files were not found.' }
    if (Test-Path -LiteralPath $archivePath) { Remove-Item -LiteralPath $archivePath }
    $archive = [IO.Compression.ZipFile]::Open($archivePath, 'Create')
    try {
        foreach ($file in $files) {
            [void][IO.Compression.ZipFileExtensions]::CreateEntryFromFile($archive, (Join-Path $root $file), $file)
        }
    } finally { $archive.Dispose() }

    & $compiler /nologo /target:exe "/out:$launcher" "/resource:$desktopScript,desktop.ps1" $source
    Assert-AgriCommand
    & $compiler /nologo /target:exe /define:SETUP "/out:$installer" "/resource:$desktopScript,desktop.ps1" `
        "/resource:$archivePath,app.zip" "/resource:$launcher,AgriLedger.exe" $source
    Assert-AgriCommand
    Write-Host "Created $installer and $launcher"
} finally {
    if (Test-Path -LiteralPath $archivePath) { Remove-Item -LiteralPath $archivePath }
    Pop-Location
}
