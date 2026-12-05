param(
    [ValidatePattern('^\d+\.\d+\.\d+$')]
    [string]$Version = '3.3.1',
    [string]$WixBin
)

$ErrorActionPreference = 'Stop'
$jpackage = (Get-Command jpackage -CommandType Application -ErrorAction Stop).Source
$jar = Join-Path (Split-Path -Parent $jpackage) 'jar.exe'
if (!$WixBin) {
    $cachedWix = Join-Path $PSScriptRoot '.deps/wix314'
    if (Test-Path -LiteralPath (Join-Path $cachedWix 'candle.exe')) { $WixBin = $cachedWix }
}
$previousPath = $env:Path

try {
    if ($WixBin) { $env:Path = "$(Resolve-Path -LiteralPath $WixBin);$env:Path" }
    if (!(Get-Command candle.exe -ErrorAction SilentlyContinue) -or
        !(Get-Command light.exe -ErrorAction SilentlyContinue)) {
        throw 'WiX 3.x dibutuhkan untuk membuat installer. Tambahkan ke PATH atau pakai -WixBin.'
    }
    & (Join-Path $PSScriptRoot 'run.ps1') -BuildOnly
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

    $build = (Resolve-Path -LiteralPath (Join-Path $PSScriptRoot 'build')).Path
    if ((Get-Item -LiteralPath $build).Attributes -band [IO.FileAttributes]::ReparsePoint) {
        throw 'Folder build harus berada langsung di dalam proyek.'
    }
    $stage = Join-Path $build ('memora-' + [guid]::NewGuid().ToString('N'))
    $stagingJars = Join-Path $stage 'input'
    $fxModules = Join-Path $stagingJars 'fx'
    $imageDir = Join-Path $stage 'image'
    $dist = Join-Path $stage 'dist'
    New-Item -ItemType Directory -Path $fxModules,$imageDir,$dist | Out-Null
    $deps = Join-Path $PSScriptRoot '.deps'
    $dependencyNames = @('opencv-4.9.0-0.jar', 'zxing-core-3.5.3.jar', 'jcodec-0.2.5.jar', 'jcodec-javase-0.2.5.jar',
        'javafx-base-21.0.11-win.jar', 'javafx-graphics-21.0.11-win.jar', 'javafx-controls-21.0.11-win.jar',
        'javafx-fxml-21.0.11-win.jar', 'javafx-swing-21.0.11-win.jar')
    foreach ($dependency in $dependencyNames) {
        $destination = if ($dependency -like 'javafx-*') { $fxModules } else { $stagingJars }
        Copy-Item -LiteralPath (Join-Path $deps $dependency) -Destination $destination
    }

    $classDir = Join-Path $PSScriptRoot 'build/classes'
    & $jar --create --file (Join-Path $stagingJars 'memora.jar') --main-class 'kilas.fx.Memora' -C $classDir kilas
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
    $imageOptions = @(
        '--type', 'app-image', '--name', 'MEMORA', '--app-version', $Version,
        '--input', $stagingJars, '--dest', $imageDir, '--main-jar', 'memora.jar',
        '--main-class', 'kilas.fx.Memora', '--add-modules', 'java.desktop,java.logging,jdk.httpserver,jdk.unsupported,jdk.unsupported.desktop,java.xml,java.scripting',
        '--java-options', '--module-path=$APPDIR/fx',
        '--java-options', '--add-modules=javafx.controls,javafx.fxml,javafx.swing',
        '--java-options', '-Dfile.encoding=UTF-8'
    )
    & $jpackage @imageOptions
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

    $installerOptions = @(
        '--type', 'exe', '--name', 'MEMORA', '--app-version', $Version,
        '--app-image', (Join-Path $imageDir 'MEMORA'), '--dest', $dist, '--temp', (Join-Path $stage 'bundle-work'),
        '--win-per-user-install', '--win-menu', '--win-menu-group', 'MEMORA', '--win-shortcut',
        '--win-upgrade-uuid', '0d20222e-42c3-47c8-9b58-db04a5b7eb6b'
    )
    & $jpackage @installerOptions
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

    $releaseDir = Join-Path $PSScriptRoot 'Installer Windows'
    New-Item -ItemType Directory -Path $releaseDir -Force | Out-Null
    $target = Join-Path $releaseDir 'MEMORA-Setup.exe'
    Copy-Item -LiteralPath (Join-Path $dist "MEMORA-$Version.exe") -Destination $target -Force
    Write-Host "Installer siap di $target"

    # Only discard the staging directory created by this successful build.
    $finished = Get-Item -LiteralPath $stage -Force
    if ($finished.FullName -eq $stage -and $finished.Parent.FullName -eq $build -and
        $finished.Name -match '^memora-[a-f0-9]{32}$' -and
        !($finished.Attributes -band [IO.FileAttributes]::ReparsePoint) -and
        !(Get-ChildItem -LiteralPath $stage -Recurse -Force -Attributes ReparsePoint)) {
        Remove-Item -LiteralPath $finished.FullName -Recurse -Force
    }
} finally {
    $env:Path = $previousPath
}
