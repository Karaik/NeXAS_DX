[CmdletBinding()]
param(
    [Parameter(Mandatory)] [string]$InputDirectory,
    [Parameter(Mandatory)] [string]$MainJar,
    [string]$Destination = (Join-Path $PSScriptRoot '../target/desktop')
)

# jpackage copies the entire input folder. Only use a dedicated directory of runtime JARs.
$ErrorActionPreference = 'Stop'
$root = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..'))
$inputPath = (Get-Item -LiteralPath $InputDirectory).FullName
$destinationPath = [IO.Path]::GetFullPath($Destination)
[xml]$pom = Get-Content -LiteralPath (Join-Path $root 'pom.xml') -Raw -Encoding utf8
$version = $pom.project.version
$main = $pom.project.properties.'main.class'
$studio = 'com.giga.nexas.stage.studio.StageStudioApplication'
$icon = Join-Path $root 'src/main/resources/icon.ico'
if ([IO.Path]::GetFileName($MainJar) -ne $MainJar -or !(Test-Path -LiteralPath (Join-Path $inputPath $MainJar) -PathType Leaf)) {
    throw 'MainJar must be the name of a JAR in InputDirectory.'
}
foreach ($item in Get-ChildItem -LiteralPath $inputPath -Force) {
    if ($item.PSIsContainer -or ($item.Extension -ne '.jar' -and $item.Name -ne 'LICENSE')) {
        throw "Unexpected desktop input: $($item.Name)"
    }
}

# All four launchers share the project icon. SFW strips artwork inside the application.
$settings = Join-Path $destinationPath 'launcher-settings'
[IO.Directory]::CreateDirectory($settings) | Out-Null

$options = @(
    '--type', 'app-image', '--name', 'NeXASConverter', '--vendor', 'Karaik',
    '--app-version', $version, '--input', $inputPath, '--dest', $destinationPath,
    '--main-jar', $MainJar, '--main-class', $main, '--icon', $icon,
    '--java-options', '-XX:-UsePerfData',
    # jdeps covers static references. Keep Windows-31J, locales and optional reflective access.
    '--add-modules', 'javafx.controls,javafx.fxml,java.desktop,java.compiler,jdk.charsets,jdk.unsupported,java.sql,java.naming,java.management,java.prefs,java.logging,jdk.localedata,jdk.zipfs',
    # The download ZIP compresses these files. Avoid decompressing modules again at every startup.
    '--jlink-options', '--strip-debug --no-header-files --no-man-pages --compress=0 --generate-cds-archive'
)
$launchers = [ordered]@{
    'NeXASStageStudio' = $studio
    'NeXASStageStudio-SFW' = $studio
    'NeXASConverter-SFW' = $main
}
foreach ($name in $launchers.Keys) {
    $file = Join-Path $settings "$name.properties"
    $properties = @("main-jar=$MainJar", "main-class=$($launchers[$name])")
    $properties += 'icon=' + $icon.Replace('\', '/')
    if ($name.EndsWith('-SFW')) {
        # Unlike default arguments, a VM option stays active when the user supplies --game.
        $properties += 'java-options=-XX:-UsePerfData -Dnexas.sfw=true'
    }
    [IO.File]::WriteAllLines($file, $properties, [Text.UTF8Encoding]::new($false))
    $options += @('--add-launcher', "$name=$file")
}
& jpackage -J-XX:-UsePerfData @options
if ($LASTEXITCODE -ne 0) { throw "jpackage failed with exit code $LASTEXITCODE" }
Write-Output (Join-Path $destinationPath 'NeXASConverter')
