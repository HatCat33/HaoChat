[CmdletBinding()]
param(
    [string]$LintXmlPath,
    [hashtable]$AllowedWarningCounts = @{
        ObsoleteLintCustomCheck = 1
        OldTargetApi = 1
        GradleDependency = 4
        NewerVersionAvailable = 4
    },
    [string]$EvidenceDirectory
)

$ErrorActionPreference = 'Stop'
$repositoryRoot = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
if ([string]::IsNullOrWhiteSpace($LintXmlPath)) {
    $LintXmlPath = Join-Path $repositoryRoot 'clients\android\app\build\reports\lint-results-debug.xml'
}
$LintXmlPath = (Resolve-Path -LiteralPath $LintXmlPath).Path
if ([string]::IsNullOrWhiteSpace($EvidenceDirectory)) {
    $localDataRoot = if ($env:HAOCHAT_LOCAL_DATA_ROOT) { $env:HAOCHAT_LOCAL_DATA_ROOT } else { 'F:\HaoChat-LocalData' }
    $EvidenceDirectory = Join-Path (Join-Path $localDataRoot 'test-results\android-lint-baseline') (Get-Date -Format 'yyyyMMdd-HHmmss')
}
New-Item -ItemType Directory -Path $EvidenceDirectory -Force | Out-Null

[xml]$document = Get-Content -LiteralPath $LintXmlPath -Raw
$issues = @($document.issues.issue)
$errors = @($issues | Where-Object { $_.severity -eq 'Error' -or $_.severity -eq 'Fatal' })
$warnings = @($issues | Where-Object severity -eq 'Warning')
$warningGroups = @($warnings | Group-Object id | Sort-Object Name)
$violations = [System.Collections.Generic.List[object]]::new()

foreach ($errorIssue in $errors) {
    $violations.Add([pscustomobject]@{
        Code = 'LINT_ERROR'
        Id = $errorIssue.id
        Actual = 1
        Allowed = 0
        Detail = $errorIssue.message
    })
}
foreach ($group in $warningGroups) {
    if (-not $AllowedWarningCounts.ContainsKey($group.Name)) {
        $violations.Add([pscustomobject]@{
            Code = 'UNAPPROVED_WARNING_ID'
            Id = $group.Name
            Actual = $group.Count
            Allowed = 0
            Detail = 'Warning ID is not in the reviewed baseline.'
        })
    } elseif ($group.Count -gt [int]$AllowedWarningCounts[$group.Name]) {
        $violations.Add([pscustomobject]@{
            Code = 'WARNING_COUNT_INCREASED'
            Id = $group.Name
            Actual = $group.Count
            Allowed = [int]$AllowedWarningCounts[$group.Name]
            Detail = 'Warning count exceeds the reviewed baseline.'
        })
    }
}

$counts = foreach ($group in $warningGroups) {
    [pscustomobject]@{
        Id = $group.Name
        Actual = $group.Count
        Allowed = if ($AllowedWarningCounts.ContainsKey($group.Name)) { [int]$AllowedWarningCounts[$group.Name] } else { 0 }
    }
}
@($counts) | Export-Csv -LiteralPath (Join-Path $EvidenceDirectory 'warning-counts.csv') -NoTypeInformation -Encoding utf8
@($violations) | Export-Csv -LiteralPath (Join-Path $EvidenceDirectory 'violations.csv') -NoTypeInformation -Encoding utf8
$result = if ($violations.Count -eq 0) { 'PASS_LINT_BASELINE' } else { 'FAIL_LINT_BASELINE' }
$summary = [ordered]@{
    capturedAt = (Get-Date).ToString('o')
    result = $result
    lintXmlPath = $LintXmlPath
    issueCount = $issues.Count
    errorCount = $errors.Count
    warningCount = $warnings.Count
    violationCount = $violations.Count
    allowedWarningCounts = $AllowedWarningCounts
}
$summary | ConvertTo-Json -Depth 5 | Out-File -LiteralPath (Join-Path $EvidenceDirectory 'summary.json') -Encoding utf8
$summary | ConvertTo-Json -Depth 5
Write-Host "Evidence: $EvidenceDirectory"
if ($violations.Count -gt 0) { exit 1 }
