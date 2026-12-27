[CmdletBinding(DefaultParameterSetName = 'Assembly')]
param(
    [Parameter(ParameterSetName = 'Assembly')]
    [ValidateSet('Jinki', 'Tsukuyomi', 'Yuri', 'Freja', 'Nagi', 'Misaki', 'Naoto', 'Katou', 'Wilhelm',
                 'Motoki', 'Sou', 'Tooru', 'Trio', 'Second', 'Eight', 'Neko')]
    [string]$From = 'Jinki',
    [Parameter(ParameterSetName = 'Assembly')]
    [switch]$VerifyInstalled,
    [Parameter(ParameterSetName = 'Assembly')]
    [switch]$RebuildAssets,
    [Parameter(ParameterSetName = 'Actor', Mandatory = $true)]
    [string]$Actor,
    [Parameter(ParameterSetName = 'Asset', Mandatory = $true)]
    [string]$Asset,
    [Parameter(ParameterSetName = 'Asset')]
    [Parameter(ParameterSetName = 'Actor')]
    [switch]$PackEdited
)

$ErrorActionPreference = 'Stop'
$root = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..'))
$previous = Get-Location
$timer = [Diagnostics.Stopwatch]::StartNew()
try {
    Set-Location -LiteralPath $root
    if ($PSCmdlet.ParameterSetName -ne 'Assembly') {
        $action = if ($PackEdited) { 'pack' } else { 'prepare' }
        $scope = if ($Actor) { @('--actor', $Actor) } else { @('--asset', $Asset) }
        & python -B tools/bfe_delivery/bhe_init.py $action @scope
        if ($LASTEXITCODE -ne 0) { throw 'Local update failed.' }
        return
    }
    & "$PSScriptRoot/Invoke-BheChecks.ps1" -Test 'TestModPipeline#assemble' -ModFrom $From -RebuildAssets:$RebuildAssets
    if ($VerifyInstalled) {
        & python -B tools/bfe_delivery/verify_assembly.py
        if ($LASTEXITCODE -ne 0) { throw 'Installed release differs from the candidate.' }
    }
    Write-Output ("Pipeline from {0} completed in {1:N1} s" -f $From, $timer.Elapsed.TotalSeconds)
} finally {
    Set-Location -LiteralPath $previous
}
