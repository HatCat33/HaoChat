[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)][string]$EvidenceDirectory,
    [Parameter(Mandatory = $true)][string]$RejectedFixtureRoot
)

$ErrorActionPreference = 'Stop'
$gate = Join-Path $PSScriptRoot 'Test-HaoChatAndroidSecretLogging.ps1'
$absent = Join-Path $EvidenceDirectory 'intentionally-absent.dex'
if (Test-Path -LiteralPath $absent) { throw 'Regression requires a missing Release input.' }

function Invoke-PartialCheck([string]$Case, [string[]]$Arguments, [int]$ExpectedExit) {
    $folder = Join-Path $EvidenceDirectory $Case
    & pwsh.exe -NoProfile -File $gate -EvidenceDirectory $folder -ReleaseDexPath $absent @Arguments | Out-Null
    if ($LASTEXITCODE -ne $ExpectedExit) { throw "Unexpected $Case exit code: $LASTEXITCODE" }
    $result = Get-Content -Raw -LiteralPath (Join-Path $folder 'summary.json') | ConvertFrom-Json
    if ($result.releaseDexChecked -or $result.missingPaths -notcontains $absent) { throw 'Release result overstated' }
    return $result
}

$normal = Invoke-PartialCheck 'missing-release' @() 2
if ($normal.result -ne 'BLOCKED_SECRET_LOGGING' -or $normal.scannedFileCount -lt 1 -or
    !$normal.debugEndpointMatched -or $normal.findingCount) { throw 'Debug evidence incomplete' }
'PASS missing Release remains blocked; real Debug DEX matched'
$rejected = Invoke-PartialCheck 'source-violation' @('-SourceRoot', $RejectedFixtureRoot) 1
if ($rejected.result -ne 'FAIL_SECRET_LOGGING') { throw 'Source violations must take priority' }
$rows = @(Get-Content -Raw -LiteralPath (Join-Path $EvidenceDirectory 'source-violation\findings.json') | ConvertFrom-Json)
if ($rows.Code -notcontains 'PRODUCTION_DEBUG_OUTPUT' -or $rows.Code -notcontains 'PRIVATE_KEY' -or
    @($rows | Where-Object { $_.Code -eq 'PRIVATE_KEY' -and $_.Detail -ne '[redacted]' }).Count) {
    throw 'Expected a rejected debug output and a redacted private-key marker'
}
'PASS redacted marker and log violations override blocked status'
