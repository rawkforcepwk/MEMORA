[CmdletBinding(DefaultParameterSetName = 'Launch')]
param(
    [Parameter(ParameterSetName = 'Build')][switch]$BuildOnly,
    [Parameter(ParameterSetName = 'Test')][switch]$SelfTest,
    [Parameter(ParameterSetName = 'UiTest')][switch]$UiTest
)

$ErrorActionPreference = 'Stop'
$javac = $null
$java = $null
foreach ($compiler in Get-Command javac -All -CommandType Application -ErrorAction SilentlyContinue) {
    $runtime = Join-Path (Split-Path -Parent $compiler.Source) 'java.exe'
    if (!(Test-Path -LiteralPath $runtime -PathType Leaf)) { continue }
    $version = & {
        $ErrorActionPreference = 'Continue'
        & $compiler.Source -version 2>&1 | ForEach-Object { "$_" }
    }
    if ("$version" -match '^javac\s+(\d+)\.' -and [int]$Matches[1] -ge 17) {
        $javac = $compiler.Source
        $java = $runtime
        break
    }
}
if (-not $javac -or -not $java) {
    throw 'Pasang JDK 17 atau lebih baru dan tambahkan java serta javac ke PATH.'
}

$dependencyDir = Join-Path $PSScriptRoot '.deps'
$classDir = Join-Path $PSScriptRoot 'build/classes'
$repositories = 'https://repo.maven.apache.org/maven2'
$ProgressPreference = 'SilentlyContinue'

function Get-DependencyJar {
    param([string]$Name, [string]$Artifact, [string]$ExpectedHash)

    $jarPath = Join-Path $dependencyDir $Name
    if ((Test-Path -LiteralPath $jarPath -PathType Leaf) -and
        (Get-FileHash -LiteralPath $jarPath -Algorithm SHA256).Hash -eq $ExpectedHash) {
        return $jarPath
    }

    Write-Host "Mengunduh $Name..."
    New-Item -ItemType Directory -Force -Path $dependencyDir | Out-Null
    $temporaryJar = "$jarPath.$PID.download"
    try {
        Invoke-WebRequest -Uri "$repositories/$Artifact" -OutFile $temporaryJar -UseBasicParsing
        if ((Get-FileHash -LiteralPath $temporaryJar -Algorithm SHA256).Hash -ne $ExpectedHash) {
            throw "Checksum $Name tidak cocok. Jalankan ulang untuk mencoba lagi."
        }
        Move-Item -LiteralPath $temporaryJar -Destination $jarPath -Force
    } finally {
        if (Test-Path -LiteralPath $temporaryJar) {
            Remove-Item -LiteralPath $temporaryJar
        }
    }
    return $jarPath
}

$jars = @(
    Get-DependencyJar 'opencv-4.9.0-0.jar' 'org/openpnp/opencv/4.9.0-0/opencv-4.9.0-0.jar' '17823D249CB8BA18BC3CDB878DB84936694D1CFAEAC0F95517E320C8A8C458D9'
    Get-DependencyJar 'zxing-core-3.5.3.jar' 'com/google/zxing/core/3.5.3/core-3.5.3.jar' '8D8064C1636FDAEF7189DD9055C7D59950A8940A12F2293956446EC3C109FD82'
    Get-DependencyJar 'jcodec-0.2.5.jar' 'org/jcodec/jcodec/0.2.5/jcodec-0.2.5.jar' '890329DAD124E8B739C1D6602A59A53C8A474DADDFF265C2561E21C498496C81'
    Get-DependencyJar 'jcodec-javase-0.2.5.jar' 'org/jcodec/jcodec-javase/0.2.5/jcodec-javase-0.2.5.jar' '8A72FF7560BCE1C89C1D815816D1304383BB4048AFEEB91F200B7A1E213AB6AE'
    Get-DependencyJar 'javafx-base-21.0.11-win.jar' 'org/openjfx/javafx-base/21.0.11/javafx-base-21.0.11-win.jar' 'ECD5A4C1D49F77DF3518CCF697702176C99A0DBBCF2BEC78793073DA90789157'
    Get-DependencyJar 'javafx-graphics-21.0.11-win.jar' 'org/openjfx/javafx-graphics/21.0.11/javafx-graphics-21.0.11-win.jar' '5B385A10D1A92FEECAD731C633CE2A4941AA347544474F0D667A37157FCB8D55'
    Get-DependencyJar 'javafx-controls-21.0.11-win.jar' 'org/openjfx/javafx-controls/21.0.11/javafx-controls-21.0.11-win.jar' '9ECD53BC4FAFF6895812373952DC0FDA2DD54F77046CD04FCCD10D49FE3B3799'
    Get-DependencyJar 'javafx-fxml-21.0.11-win.jar' 'org/openjfx/javafx-fxml/21.0.11/javafx-fxml-21.0.11-win.jar' 'D60B84EEC6FDA4717C38B8D2B8E8EDF1265D1536BC7BE483A094716DA6586272'
    Get-DependencyJar 'javafx-swing-21.0.11-win.jar' 'org/openjfx/javafx-swing/21.0.11/javafx-swing-21.0.11-win.jar' 'FD295F088E983A247B20FB7F500E39DA0490387BD86726D5E6C2BD5CAF58CBF2'
)
$dependencyClasspath = $jars -join [IO.Path]::PathSeparator
New-Item -ItemType Directory -Force -Path $classDir | Out-Null
$sourceDir = Join-Path $PSScriptRoot 'src'
$sourcePaths = (Get-ChildItem -LiteralPath $sourceDir -Filter '*.java' -File -Recurse).FullName
& $javac --release 17 -encoding UTF-8 -cp $dependencyClasspath -d $classDir @sourcePaths
if ($LASTEXITCODE -ne 0) {
    exit $LASTEXITCODE
}
$resources = Join-Path $PSScriptRoot 'resources/kilas'
Copy-Item -LiteralPath $resources -Destination $classDir -Recurse -Force
if ($BuildOnly) {
    Write-Host 'Kompilasi selesai.'
    exit 0
}

$classPath = "$classDir$([IO.Path]::PathSeparator)$dependencyClasspath"
$main = 'kilas.fx.Memora'
$appArguments = @()
if ($SelfTest) {
    $appArguments = @('--self-test')
}
if ($UiTest) {
    $testDir = Join-Path $PSScriptRoot 'build/ui-test'
    New-Item -ItemType Directory -Force -Path $testDir | Out-Null
    & $javac --release 17 -encoding UTF-8 -cp $classPath -d $testDir (Join-Path $PSScriptRoot 'tests/kilas/fx/UiCheck.java')
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
    $classPath += "$([IO.Path]::PathSeparator)$testDir"
    $main = 'kilas.fx.UiCheck'
}
$fxPath = ($jars | Where-Object { [IO.Path]::GetFileName($_) -like 'javafx-*' }) -join [IO.Path]::PathSeparator
& $java '-Dfile.encoding=UTF-8' --module-path $fxPath --add-modules 'javafx.controls,javafx.fxml,javafx.swing' -cp $classPath $main @appArguments
exit $LASTEXITCODE
