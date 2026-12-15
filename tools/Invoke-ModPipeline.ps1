[CmdletBinding()]
param(
    [ValidateSet('Jinki', 'Tsukuyomi', 'Yuri', 'Freja', 'Nagi', 'Misaki', 'Naoto', 'Katou', 'Wilhelm',
                 'Motoki', 'Sou', 'Tooru', 'Trio', 'Second', 'Eight')]
    [string]$From = 'Jinki',
    [switch]$VerifyInstalled
)

$ErrorActionPreference = 'Stop'
$root = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..'))
$previous = Get-Location
$timer = [Diagnostics.Stopwatch]::StartNew()
try {
    Set-Location -LiteralPath $root
    & "$PSScriptRoot/Invoke-BheChecks.ps1" -Test 'TestModPipeline#assemble' -ModFrom $From
    if ($VerifyInstalled) {
        & python -B tools/bfe_delivery/verify_assembly.py
        if ($LASTEXITCODE -ne 0) { throw 'Installed release differs from the candidate.' }
    }
    Write-Output ("Pipeline from {0} completed in {1:N1} s" -f $From, $timer.Elapsed.TotalSeconds)
} finally {
    Set-Location -LiteralPath $previous
}
