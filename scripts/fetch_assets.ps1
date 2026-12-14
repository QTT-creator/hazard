[CmdletBinding()]
param(
    [string]$SourceDir = $env:HAZARD_ASSET_SOURCE,
    [string]$Root = "",
    [switch]$VerifyOnly,
    [switch]$RequireModels
)

$ErrorActionPreference = "Stop"
$ProgressPreference = "SilentlyContinue"
try { [Console]::OutputEncoding = [System.Text.Encoding]::UTF8 } catch { }

if ([string]::IsNullOrWhiteSpace($Root)) {
    $Root = Split-Path -Parent $PSScriptRoot
}
if (-not (Test-Path -LiteralPath $Root)) {
    Write-Host "ERROR: root directory not found: $Root"
    exit 2
}
$Root = (Resolve-Path -LiteralPath $Root).Path
$lockPath = Join-Path $Root "scripts\assets.lock.json"
if (-not (Test-Path -LiteralPath $lockPath)) {
    Write-Host "ERROR: lock file not found: $lockPath"
    exit 2
}
$lock = Get-Content -LiteralPath $lockPath -Raw -Encoding UTF8 | ConvertFrom-Json

function Get-Sha256 {
    param([string]$Path)
    return (Get-FileHash -LiteralPath $Path -Algorithm SHA256).Hash.ToLowerInvariant()
}

function Move-Verified {
    param([string]$TempPath, [string]$DestPath, [string]$Expected)
    $actual = Get-Sha256 -Path $TempPath
    if ($actual -eq $Expected) {
        Move-Item -LiteralPath $TempPath -Destination $DestPath -Force
        return $true
    }
    Write-Host "  SHA256 mismatch: expected $Expected, got $actual"
    Remove-Item -LiteralPath $TempPath -Force -ErrorAction SilentlyContinue
    return $false
}

function Copy-FromSource {
    param([string]$DestPath, [string]$Expected)
    if ([string]::IsNullOrWhiteSpace($SourceDir)) { return $false }
    $src = Join-Path $SourceDir (Split-Path -Leaf $DestPath)
    if (-not (Test-Path -LiteralPath $src)) { return $false }
    $dir = Split-Path -Parent $DestPath
    if (-not (Test-Path -LiteralPath $dir)) {
        New-Item -ItemType Directory -Force -Path $dir | Out-Null
    }
    $tmp = "$DestPath.tmp"
    try {
        Copy-Item -LiteralPath $src -Destination $tmp -Force
    } catch {
        Write-Host "  copy failed: $($_.Exception.Message)"
        return $false
    }
    return (Move-Verified -TempPath $tmp -DestPath $DestPath -Expected $Expected)
}

function Download-Asset {
    param([string]$DestPath, [string]$Expected, $Urls)
    try {
        [Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
    } catch {
        # Ignore on runtimes where this API is unavailable.
    }
    $dir = Split-Path -Parent $DestPath
    if (-not (Test-Path -LiteralPath $dir)) {
        New-Item -ItemType Directory -Force -Path $dir | Out-Null
    }
    $tmp = "$DestPath.download"
    foreach ($url in $Urls) {
        Write-Host "Downloading: $url"
        try {
            if (Test-Path -LiteralPath $tmp) { Remove-Item -LiteralPath $tmp -Force }
            Invoke-WebRequest -Uri $url -OutFile $tmp -UseBasicParsing
            if (Move-Verified -TempPath $tmp -DestPath $DestPath -Expected $Expected) {
                return $true
            }
        } catch {
            Write-Host "  download failed: $($_.Exception.Message)"
            if (Test-Path -LiteralPath $tmp) { Remove-Item -LiteralPath $tmp -Force }
        }
    }
    return $false
}

$failed = $false
$downloadFailed = $false
$missingModels = @()
$okCount = 0

foreach ($asset in $lock.assets) {
    $path = [string]$asset.path
    $dest = Join-Path $Root ($path -replace '/', '\')
    $expected = [string]$asset.sha256
    $kind = [string]$asset.kind
    $required = [bool]$asset.required

    if (Test-Path -LiteralPath $dest) {
        $actual = Get-Sha256 -Path $dest
        if ($actual -eq $expected) {
            Write-Host "[OK]      $path"
            $okCount++
        } else {
            Write-Host "[FAIL]    $path (SHA256 mismatch)"
            Write-Host "          expected: $expected"
            Write-Host "          actual:   $actual"
            $failed = $true
        }
        continue
    }

    if (-not $VerifyOnly -and -not [string]::IsNullOrWhiteSpace($SourceDir)) {
        if (Copy-FromSource -DestPath $dest -Expected $expected) {
            Write-Host "[COPIED]  $path"
            $okCount++
            continue
        }
    }

    if (-not $VerifyOnly -and $kind -eq "aar" -and $asset.urls -and $asset.urls.Count -gt 0) {
        if (Download-Asset -DestPath $dest -Expected $expected -Urls $asset.urls) {
            Write-Host "[FETCHED] $path"
            $okCount++
            continue
        }
        Write-Host "[FAIL]    $path (download failed)"
        $downloadFailed = $true
        $failed = $true
        continue
    }

    Write-Host "[MISSING] $path"
    Write-Host "          kind=$kind required=$required license=$($asset.license)"
    if ($asset.source) { Write-Host "          source=$($asset.source)" }
    if ($required) { $failed = $true }
    if ($kind -eq "model") {
        $missingModels += $path
        if ($RequireModels -and $path -eq [string]$lock.defaultModel) {
            Write-Host "          required by -RequireModels"
            $failed = $true
        }
    }
}

if (-not $VerifyOnly -and -not [string]::IsNullOrWhiteSpace($SourceDir)) {
    $testSrc = Join-Path $SourceDir "test"
    if (Test-Path -LiteralPath $testSrc) {
        $testDst = Join-Path $Root "app\src\main\assets\test"
        if (-not (Test-Path -LiteralPath $testDst)) {
            New-Item -ItemType Directory -Force -Path $testDst | Out-Null
        }
        $imgs = @(Get-ChildItem -LiteralPath $testSrc -Filter "*.jpg" -File)
        foreach ($img in $imgs) {
            Copy-Item -LiteralPath $img.FullName -Destination $testDst -Force
        }
        if ($imgs.Count -gt 0) {
            Write-Host "[COPIED]  $($imgs.Count) test image(s) -> app/src/main/assets/test/"
        }
    }
}

Write-Host ""
if ($missingModels.Count -gt 0) {
    Write-Host "Missing model file(s):"
    foreach ($m in $missingModels) { Write-Host "  - $m" }
    Write-Host ""
    Write-Host "Models are not redistributed in this repository."
    Write-Host "Obtain them from the original sources, then run:"
    Write-Host "  powershell -ExecutionPolicy Bypass -File scripts\fetch_assets.ps1 -SourceDir <dir>"
    Write-Host "The app can still build without models, but inference will fail at runtime."
}

if ($downloadFailed) {
    Write-Host "ERROR: one or more downloads failed."
    exit 3
}
if ($failed) {
    Write-Host "ERROR: required assets are missing or failed verification."
    exit 2
}
Write-Host "All checked assets are ready."
exit 0
