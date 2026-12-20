[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)][string]$ExistingScreenshot,
    [Parameter(Mandatory = $true)][string]$UniformCapture
)

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'Assert-HaoChatScreenshot.ps1')
Assert-HaoChatScreenshot -Path $ExistingScreenshot
'PASS existing varied capture'
foreach ($case in @(
    @{ Path = $UniformCapture; Code = 'CAPTURE_UNIFORM' },
    @{ Path = $PSCommandPath; Code = 'CAPTURE_FORMAT' }
)) {
    try {
        Assert-HaoChatScreenshot -Path $case.Path
        throw 'Unexpected acceptance of invalid capture.'
    } catch {
        if (-not $_.Exception.Message.StartsWith($case.Code + ':')) { throw }
        "PASS rejected $($case.Code)"
    }
}
