# Installs the TunerStudio MCP bridge plugin on Windows.
#
# By default this downloads the prebuilt jar from the latest GitHub release (no JDK needed).
# If bridge\build\tsmcp-bridge.jar exists next to this script, that local build is used instead.
#
#   powershell -ExecutionPolicy Bypass -File install.ps1
#   powershell -ExecutionPolicy Bypass -File install.ps1 -FromSource            # build with a JDK first
#   powershell -ExecutionPolicy Bypass -File install.ps1 -FromSource -TsHome "D:\TunerStudioMS"
#
# Or without cloning:
#   irm https://raw.githubusercontent.com/elliotjarnit/tunerstudio-mcp/main/install.ps1 | iex

param(
    [switch]$FromSource,
    [string]$TsHome = $env:TS_HOME,
    [string]$JdkBin = $env:JDK_BIN,
    [string]$JarUrl = 'https://github.com/elliotjarnit/tunerstudio-mcp/releases/latest/download/tsmcp-bridge.jar'
)

$ErrorActionPreference = 'Stop'
$ProgressPreference = 'SilentlyContinue'

$Here = if ($PSScriptRoot) { $PSScriptRoot } else { (Get-Location).Path }
$LocalJar = Join-Path $Here 'bridge\build\tsmcp-bridge.jar'
$Plugins = Join-Path $env:USERPROFILE '.efiAnalytics\TunerStudio\plugins'
$Target = Join-Path $Plugins 'tsmcp-bridge.jar'

function Find-TunerStudio {
    $candidates = @(
        "${env:ProgramFiles(x86)}\EFIAnalytics\TunerStudioMS",
        "$env:ProgramFiles\EFIAnalytics\TunerStudioMS",
        "$env:LOCALAPPDATA\EFIAnalytics\TunerStudioMS"
    )
    foreach ($c in $candidates) {
        if ($c -and (Test-Path (Join-Path $c 'TunerStudioMS.jar'))) { return $c }
    }
    return $null
}

function Find-Javac {
    if ($JdkBin -and (Test-Path (Join-Path $JdkBin 'javac.exe'))) { return $JdkBin }
    if ($env:JAVA_HOME -and (Test-Path (Join-Path $env:JAVA_HOME 'bin\javac.exe'))) {
        return (Join-Path $env:JAVA_HOME 'bin')
    }
    $cmd = Get-Command javac.exe -ErrorAction SilentlyContinue
    if ($cmd) { return (Split-Path $cmd.Source) }
    return $null
}

function Build-FromSource {
    if (-not $TsHome) { $script:TsHome = Find-TunerStudio }
    if (-not $TsHome -or -not (Test-Path (Join-Path $TsHome 'TunerStudioMS.jar'))) {
        throw 'TunerStudioMS.jar not found. Pass -TsHome "<folder containing TunerStudioMS.jar>".'
    }
    $bin = Find-Javac
    if (-not $bin) { throw 'No javac found. Install a JDK 17+ or pass -JdkBin "<jdk>\bin".' }

    $src = Join-Path $Here 'bridge\src\tsmcp'
    if (-not (Test-Path $src)) { throw "Source not found at $src. Run this from a clone of the repository." }

    $out = Join-Path $Here 'bridge\build'
    if (Test-Path $out) { Remove-Item -Recurse -Force $out }
    $classes = Join-Path $out 'classes'
    New-Item -ItemType Directory -Force $classes | Out-Null

    $cp = @(
        (Join-Path $TsHome 'TunerStudioMS.jar'),
        (Join-Path $TsHome 'lib\TunerStudioPluginAPI.jar'),
        (Join-Path $TsHome 'lib\gson-2.9.0.jar')
    ) -join ';'
    $files = Get-ChildItem (Join-Path $src '*.java') | ForEach-Object { $_.FullName }

    & (Join-Path $bin 'javac.exe') --release 8 -Xlint:-options -nowarn -cp $cp -d $classes @files
    if ($LASTEXITCODE -ne 0) { throw 'javac failed' }
    & (Join-Path $bin 'jar.exe') --create --file $LocalJar --manifest (Join-Path $Here 'bridge\MANIFEST.MF') -C $classes .
    if ($LASTEXITCODE -ne 0) { throw 'jar failed' }
    Write-Host "Built $LocalJar"
}

New-Item -ItemType Directory -Force $Plugins | Out-Null

if ($FromSource) { Build-FromSource }

if (Test-Path $LocalJar) {
    Copy-Item -Force $LocalJar $Target
    Write-Host "Installed local build to $Target"
} else {
    Write-Host "Downloading $JarUrl"
    [Net.ServicePointManager]::SecurityProtocol = [Net.ServicePointManager]::SecurityProtocol -bor [Net.SecurityProtocolType]::Tls12
    $part = "$Target.part"
    try {
        Invoke-WebRequest -UseBasicParsing -Uri $JarUrl -OutFile $part
    } catch {
        Remove-Item -Force -ErrorAction SilentlyContinue $part
        throw "Download failed ($($_.Exception.Message)). To build from source instead (needs a JDK 17+): install.ps1 -FromSource"
    }
    Move-Item -Force $part $Target
    Write-Host "Installed $Target"
}

$configFile = Join-Path $env:USERPROFILE '.efiAnalytics\TunerStudio\mcp-bridge\config.properties'
Write-Host ''
Write-Host 'Next:'
Write-Host '  1. Restart TunerStudio. Tools > TunerStudio Plug-ins > MCP Bridge shows the endpoint.'
Write-Host '  2. Register it with your MCP client, e.g.:'
Write-Host '       claude mcp add --transport http tunerstudio http://127.0.0.1:8765/mcp'
Write-Host ''
Write-Host "Settings (port, read-only mode, what is allowed): $configFile"
Write-Host "To remove: delete $Target and restart TunerStudio."
