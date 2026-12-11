[CmdletBinding()]
param([string]$EvidenceDirectory)

$ErrorActionPreference = 'Stop'
$repositoryRoot = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
if (-not $EvidenceDirectory) {
    $localDataRoot = if ($env:HAOCHAT_LOCAL_DATA_ROOT) { $env:HAOCHAT_LOCAL_DATA_ROOT } else { 'F:\HaoChat-LocalData' }
    $EvidenceDirectory = Join-Path (Join-Path $localDataRoot 'test-results\android-quality-gates') (Get-Date -Format 'yyyyMMdd-HHmmss')
}
New-Item -ItemType Directory -Path $EvidenceDirectory -Force | Out-Null
$stages = @()

function Add-Stage {
    param([string]$Name, [string]$Status, [int]$ExitCode, [long]$DurationMs, [string]$Evidence, [string]$Detail)
    $script:stages += [pscustomobject]@{ Name = $Name; Status = $Status; ExitCode = $ExitCode; DurationMs = $DurationMs; Evidence = $Evidence; Detail = $Detail }
}

$syntaxStart = Get-Date
$syntaxErrors = @()
foreach ($scriptFile in Get-ChildItem -LiteralPath $PSScriptRoot -Filter '*.ps1') {
    $errors = $null
    $tokens = $null
    [Management.Automation.Language.Parser]::ParseFile($scriptFile.FullName, [ref]$tokens, [ref]$errors) | Out-Null
    foreach ($error in @($errors)) { $syntaxErrors += "$($scriptFile.Name): $($error.Message)" }
}
$syntaxDuration = [long]((Get-Date) - $syntaxStart).TotalMilliseconds
if ($syntaxErrors.Count -gt 0) {
    Add-Stage 'PowerShellSyntax' 'FAIL' 1 $syntaxDuration $PSScriptRoot ($syntaxErrors -join '; ')
} else {
    Add-Stage 'PowerShellSyntax' 'PASS' 0 $syntaxDuration $PSScriptRoot "Parsed $((Get-ChildItem -LiteralPath $PSScriptRoot -Filter '*.ps1').Count) scripts."
}

if ($syntaxErrors.Count -eq 0) {
    $gateSpecs = @(
        @{ Name = 'LintBaseline'; Script = 'Test-HaoChatAndroidLintBaseline.ps1'; Folder = 'lint' },
        @{ Name = 'ManifestSecurity'; Script = 'Test-HaoChatAndroidManifestSecurity.ps1'; Folder = 'manifest' },
        @{ Name = 'SecretLogging'; Script = 'Test-HaoChatAndroidSecretLogging.ps1'; Folder = 'secret-logging' },
        @{ Name = 'StorageSecurity'; Script = 'Test-HaoChatAndroidStorageSecurity.ps1'; Folder = 'storage-security' },
        @{ Name = 'AcceptancePack'; Script = 'Test-HaoChatAndroidAcceptancePack.ps1'; Folder = 'acceptance-pack' }
    )
    foreach ($gate in $gateSpecs) {
        $stageEvidence = Join-Path $EvidenceDirectory $gate.Folder
        $started = Get-Date
        $global:LASTEXITCODE = 0
        & (Join-Path $PSScriptRoot $gate.Script) -EvidenceDirectory $stageEvidence *> (Join-Path $EvidenceDirectory "$($gate.Folder).log")
        $code = [int]$global:LASTEXITCODE
        $duration = [long]((Get-Date) - $started).TotalMilliseconds
        $status = if ($code -eq 0) { 'PASS' } elseif ($code -eq 2) { 'BLOCKED' } else { 'FAIL' }
        Add-Stage $gate.Name $status $code $duration $stageEvidence "See stage summary and log."
    }
}

$stages | Export-Csv -LiteralPath (Join-Path $EvidenceDirectory 'stages.csv') -NoTypeInformation -Encoding utf8
$hasFail = @($stages | Where-Object Status -eq 'FAIL').Count -gt 0
$hasBlocked = @($stages | Where-Object Status -eq 'BLOCKED').Count -gt 0
$result = if ($hasFail) { 'FAIL_ANDROID_QUALITY_GATES' } elseif ($hasBlocked) { 'BLOCKED_ANDROID_QUALITY_GATES' } else { 'PASS_ANDROID_QUALITY_GATES' }
$exitCode = if ($hasFail) { 1 } elseif ($hasBlocked) { 2 } else { 0 }
$summary = [ordered]@{
    capturedAt = (Get-Date).ToString('o')
    result = $result
    exitCode = $exitCode
    stageCount = $stages.Count
    passCount = @($stages | Where-Object Status -eq 'PASS').Count
    failCount = @($stages | Where-Object Status -eq 'FAIL').Count
    blockedCount = @($stages | Where-Object Status -eq 'BLOCKED').Count
    evidenceDirectory = $EvidenceDirectory
}
$summary | ConvertTo-Json -Depth 5 | Out-File -LiteralPath (Join-Path $EvidenceDirectory 'summary.json') -Encoding utf8
$summary | ConvertTo-Json -Depth 5
if ($exitCode -ne 0) { exit $exitCode }
