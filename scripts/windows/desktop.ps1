$ErrorActionPreference = 'Stop'
$ProgressPreference = 'SilentlyContinue'
$check = $env:AGRILEDGER_CHECK -eq '1'
$exe = $env:AGRILEDGER_EXE
$install = Join-Path $env:LOCALAPPDATA 'AgriLedger'
$app = Join-Path $install 'app'
$checkout = $null
for ($folder = [IO.DirectoryInfo](Split-Path -Parent $exe); $folder; $folder = $folder.Parent) {
    if ((Test-Path -LiteralPath (Join-Path $folder.FullName '.git')) -and
        (Test-Path -LiteralPath (Join-Path $folder.FullName 'docker-compose.yml')) -and
        (Test-Path -LiteralPath (Join-Path $folder.FullName '.env'))) {
        $checkout = $folder.FullName
        break
    }
}

function Get-Docker {
    $command = Get-Command docker.exe -ErrorAction SilentlyContinue
    if ($command) { return $command.Source }
    foreach ($directory in @("$env:LOCALAPPDATA\Programs\DockerDesktop", "$env:ProgramFiles\Docker\Docker")) {
        $cli = Join-Path $directory 'resources\bin\docker.exe'
        if (Test-Path -LiteralPath $cli) { return $cli }
    }
    throw 'Install Docker Desktop for Windows from docs.docker.com, then open AgriLedger again.'
}

function Get-ComposeArgs($project) {
    $compose = @('--context', 'desktop-linux', 'compose', '--project-directory', $project,
        '--env-file', (Join-Path $project '.env'), '-f', (Join-Path $project 'docker-compose.yml'))
    if ($project -eq $app) { $compose += @('--project-name', 'agriledger-windows') }
    return $compose
}

function Install-Files($destination) {
    Add-Type -AssemblyName System.IO.Compression
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    $bundle = [Reflection.Assembly]::LoadFile($exe)
    $archive = [IO.Compression.ZipArchive]::new($bundle.GetManifestResourceStream('app.zip'))
    try {
        # shortcut: setup overwrites bundled files in place. Stage a replacement if a later release removes source files.
        foreach ($entry in $archive.Entries) {
            $target = Join-Path $destination $entry.FullName
            [void][IO.Directory]::CreateDirectory((Split-Path -Parent $target))
            [IO.Compression.ZipFileExtensions]::ExtractToFile($entry, $target, $true)
        }
    } finally { $archive.Dispose() }
    & (Join-Path $destination 'scripts/setup.ps1') 6>$null
}

function Write-Launcher($destination) {
    $bundle = [Reflection.Assembly]::LoadFile($exe)
    $source = $bundle.GetManifestResourceStream('AgriLedger.exe')
    try {
        $target = [IO.File]::Create($destination)
        try { $source.CopyTo($target) } finally { $target.Dispose() }
    } finally { $source.Dispose() }
}

function Write-Shortcut($path, $launcher) {
    $shell = New-Object -ComObject WScript.Shell
    $shortcut = $shell.CreateShortcut($path)
    $shortcut.TargetPath = $launcher
    $shortcut.WorkingDirectory = Split-Path -Parent $launcher
    $shortcut.Save()
}

function Test-Engine($docker) {
    $ErrorActionPreference = 'Continue'
    $os = & $docker --context desktop-linux info --format '{{.OSType}}' 2>$null
    return ($LASTEXITCODE -eq 0 -and $os -eq 'linux')
}

try {
    if ($env:AGRILEDGER_MODE -eq 'setup') {
        if ($check) {
            $tempRoot = Split-Path -Parent $exe
            $scratch = Join-Path $tempRoot ('check-' + [Guid]::NewGuid())
            $testInstall = Join-Path $scratch 'AgriLedger'
            $testApp = Join-Path $testInstall 'app'
            try {
                Install-Files $testApp
                $envPath = Join-Path $testApp '.env'
                $firstEnv = [IO.File]::ReadAllText($envPath)
                Install-Files $testApp
                if ([IO.File]::ReadAllText($envPath) -cne $firstEnv) {
                    throw 'Setup changed the existing local credentials.'
                }
                $testLauncher = Join-Path $testInstall 'AgriLedger.exe'
                Write-Launcher $testLauncher
                [IO.File]::WriteAllText((Join-Path $testInstall 'project.txt'), $testApp)
                Write-Shortcut (Join-Path $scratch 'AgriLedger.lnk') $testLauncher
                $env:LOCALAPPDATA = $scratch
                & $testLauncher --check
                if ($LASTEXITCODE -ne 0) { throw 'The embedded launcher failed its check.' }
                [Console]::WriteLine('Setup check passed. The project, launcher and shortcut were created, and credentials survived reinstall.')
            } finally {
                $resolved = Resolve-Path -LiteralPath $scratch -ErrorAction SilentlyContinue
                if ($resolved -and (Split-Path -Parent $resolved.Path).TrimEnd('\') -eq $tempRoot.TrimEnd('\')) {
                    Remove-Item -LiteralPath $resolved.Path -Recurse -Force
                }
            }
            exit 0
        }

        [void][IO.Directory]::CreateDirectory($install)
        $projectFile = Join-Path $install 'project.txt'
        if (!$checkout -and (Test-Path -LiteralPath $projectFile)) {
            $previous = Get-Content -LiteralPath $projectFile -Raw
            if ($previous -and $previous -ne $app -and (Test-Path -LiteralPath (Join-Path $previous 'docker-compose.yml'))) {
                $checkout = $previous
            }
        }
        $newInstall = !$checkout -and !(Test-Path -LiteralPath (Join-Path $app '.env'))
        if (!$checkout) { Install-Files $app }
        $project = if ($checkout) { $checkout } else { $app }
        [IO.File]::WriteAllText($projectFile, $project)
        $launcher = Join-Path $install 'AgriLedger.exe'
        Write-Launcher $launcher

        $desktop = [Environment]::GetFolderPath('DesktopDirectory')
        Write-Shortcut (Join-Path $desktop 'AgriLedger.lnk') $launcher

        Add-Type -AssemblyName System.Windows.Forms
        $message = 'Setup complete. Open AgriLedger from your desktop to start it.'
        if ($newInstall) {
            $message += "`n`nSign in as owner. Copy the initial password to your clipboard?"
            if ([Windows.Forms.MessageBox]::Show($message, 'AgriLedger Setup', 'YesNo') -eq 'Yes') {
                $entry = Get-Content -LiteralPath (Join-Path $app '.env') | Where-Object { $_ -like 'OWNER_PASSWORD=*' }
                [Windows.Forms.Clipboard]::SetText(($entry -replace '^OWNER_PASSWORD=', ''))
            }
        } else { [void][Windows.Forms.MessageBox]::Show($message, 'AgriLedger Setup') }
        exit 0
    }

    $projectFile = Join-Path (Split-Path -Parent $exe) 'project.txt'
    $project = if (Test-Path -LiteralPath $projectFile) {
        Get-Content -LiteralPath $projectFile -Raw
    } else { $checkout }
    if (!$project -or !(Test-Path -LiteralPath (Join-Path $project 'docker-compose.yml')) -or
        !(Test-Path -LiteralPath (Join-Path $project '.env'))) { throw 'Run AgriLedger-Setup.exe first.' }

    $docker = Get-Docker
    $compose = Get-ComposeArgs $project
    if ($check) {
        & $docker @compose config --quiet
        if ($LASTEXITCODE -ne 0) { throw 'The Compose project is invalid.' }
        [Console]::WriteLine('Launcher check passed.')
        exit 0
    }

    if (!(Test-Engine $docker)) {
        [Console]::WriteLine('Starting Docker Desktop...')
        & $docker desktop start --timeout 120
        if ($LASTEXITCODE -ne 0 -or !(Test-Engine $docker)) { throw 'Start Docker Desktop in Linux container mode, then reopen AgriLedger.' }
    }
    [Console]::WriteLine('Starting AgriLedger. The first launch can take several minutes.')
    & $docker @compose up --detach --wait --wait-timeout 240
    if ($LASTEXITCODE -ne 0) { throw 'AgriLedger could not start. Check the Docker Compose output above.' }
    $binding = & $docker @compose port frontend 8080
    if ($LASTEXITCODE -ne 0 -or $binding -notmatch '^127\.0\.0\.1:(\d+)$') { throw 'The local AgriLedger address could not be found.' }
    Start-Process "http://$binding"
    exit 0
} catch {
    $message = $_.Exception.Message
    [Console]::Error.WriteLine($message)
    if (!$check) {
        Add-Type -AssemblyName System.Windows.Forms
        [void][Windows.Forms.MessageBox]::Show($message, 'AgriLedger', 'OK', 'Error')
    }
    exit 1
}
