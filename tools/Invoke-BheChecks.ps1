[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)]
    [ValidatePattern('^[A-Za-z0-9_.$,#*?]+$')]
    [string]$Test,
    [ValidatePattern('^[1-9][0-9]*[mMgG]$')]
    [string]$Heap = '6g',
    [string]$BuildRoot = '',
    [ValidatePattern('^[A-Za-z]+$')]
    [string]$ModFrom,
    [switch]$RebuildAssets
)

$ErrorActionPreference = 'Stop'
$repoRoot = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..'))

function Assert-OwnedPath([string]$Path) {
    $full = [IO.Path]::GetFullPath($Path)
    if (-not $full.StartsWith($repoRoot + [IO.Path]::DirectorySeparatorChar,
            [StringComparison]::OrdinalIgnoreCase)) {
        throw "Output escapes repository: $full"
    }
    $cursor = $full
    while ($cursor) {
        if (Test-Path -LiteralPath $cursor) {
            $item = Get-Item -LiteralPath $cursor -Force
            if (($item.Attributes -band [IO.FileAttributes]::ReparsePoint) -ne 0) {
                throw "Reparse point is not allowed for managed output: $cursor"
            }
        }
        $cursor = [IO.Path]::GetDirectoryName($cursor)
    }
    return $full
}

$temporary = Assert-OwnedPath (Join-Path $repoRoot 'target/bhe-tmp')
$repository = Assert-OwnedPath (Join-Path $repoRoot '.mvn/repository')
$resolvedBuildRoot = $null
if (-not [string]::IsNullOrWhiteSpace($BuildRoot)) {
    $resolvedBuildRoot = Assert-OwnedPath $BuildRoot
    $targetPrefix = (Join-Path $repoRoot 'target') + [IO.Path]::DirectorySeparatorChar
    if (-not $resolvedBuildRoot.StartsWith($targetPrefix, [StringComparison]::OrdinalIgnoreCase)) {
        throw "Playable build root must be a strict child of repository target: $resolvedBuildRoot"
    }
}
$maven = Get-Command mvn.cmd -CommandType Application -ErrorAction Stop | Select-Object -First 1
$keys = @('TEMP', 'TMP', 'TMPDIR', 'MAVEN_OPTS', 'PYTHONDONTWRITEBYTECODE')
$previous = @{}
foreach ($key in $keys) { $previous[$key] = [Environment]::GetEnvironmentVariable($key, 'Process') }
$previousLocation = Get-Location
$previousConsoleEncoding = [Console]::OutputEncoding
try {
    [IO.Directory]::CreateDirectory($temporary) | Out-Null
    [IO.Directory]::CreateDirectory($repository) | Out-Null
    $env:TEMP = $temporary
    $env:TMP = $temporary
    $env:TMPDIR = $temporary
    $env:PYTHONDONTWRITEBYTECODE = '1'
    $tmpOption = '-Djava.io.tmpdir="' + $temporary + '"'
    # JDK 17 uses sun.* for the standard streams. Newer JDKs use stdout/stderr.encoding.
    $encodingOptions = '-Dfile.encoding=UTF-8 -Dsun.stdout.encoding=UTF-8 -Dsun.stderr.encoding=UTF-8 -Dstdout.encoding=UTF-8 -Dstderr.encoding=UTF-8'
    $env:MAVEN_OPTS = (($previous['MAVEN_OPTS'], $tmpOption, $encodingOptions) -join ' ').Trim()
    if ($previousConsoleEncoding.CodePage -ne 65001) {
        [Console]::OutputEncoding = [Text.UTF8Encoding]::new($false)
    }
    Set-Location -LiteralPath $repoRoot
    $mavenArguments = @('-q', "-Dtest=$Test", "-Dmaven.repo.local=$repository",
        "-DargLine=-Xmx$Heap $tmpOption $encodingOptions", 'test')
    if ($resolvedBuildRoot) { $mavenArguments += "-Dbhe.playableBuildRoot=$resolvedBuildRoot" }
    if ($ModFrom) { $mavenArguments += "-Dmod.from=$ModFrom" }
    if ($RebuildAssets) { $mavenArguments += '-Dmod.rebuildAssets=true' }
    & $maven.Source @mavenArguments
    if ($LASTEXITCODE -ne 0) { throw "Maven exited with code $LASTEXITCODE" }
}
finally {
    Set-Location -LiteralPath $previousLocation.Path
    foreach ($key in $keys) {
        $value = $previous[$key]
        # PowerShell otherwise binds an absent string as an empty environment entry.
        if ($null -eq $value) { $value = [NullString]::Value }
        [Environment]::SetEnvironmentVariable($key, $value, 'Process')
    }
    if ($previousConsoleEncoding.CodePage -ne 65001) {
        [Console]::OutputEncoding = $previousConsoleEncoding
    }
}
