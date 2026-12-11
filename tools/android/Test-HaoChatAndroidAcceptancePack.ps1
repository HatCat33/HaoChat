[CmdletBinding()]
param([string]$EvidenceDirectory)

$ErrorActionPreference = 'Stop'
$repositoryRoot = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
if (-not $EvidenceDirectory) {
    $localDataRoot = if ($env:HAOCHAT_LOCAL_DATA_ROOT) { $env:HAOCHAT_LOCAL_DATA_ROOT } else { 'F:\HaoChat-LocalData' }
    $EvidenceDirectory = Join-Path (Join-Path $localDataRoot 'test-results\android-acceptance-pack') (Get-Date -Format 'yyyyMMdd-HHmmss')
}
New-Item -ItemType Directory -Path $EvidenceDirectory -Force | Out-Null
$sessionPath = Join-Path $repositoryRoot 'docs\SESSION_HANDOFF.md'
$reportsPath = Join-Path $repositoryRoot 'docs\reports'
if (-not (Test-Path $sessionPath) -or -not (Test-Path $reportsPath -PathType Container)) {
    $summary = [ordered]@{ capturedAt = (Get-Date).ToString('o'); result = 'BLOCKED_ACCEPTANCE_PACK'; sessionPath = $sessionPath; reportsPath = $reportsPath }
    $summary | ConvertTo-Json | Out-File (Join-Path $EvidenceDirectory 'summary.json') -Encoding utf8
    $summary | ConvertTo-Json
    exit 2
}

$session = Get-Content -Raw $sessionPath
$ids = @(
    [regex]::Matches($session, 'HC-[A-Z0-9]+(?:-[A-Z0-9]+)*-UX\d+(?:-UX\d+)?') |
        ForEach-Object Value |
        Sort-Object -Unique |
        Where-Object {
            (Test-Path -LiteralPath (Join-Path $repositoryRoot "docs\acceptance\$_.md")) -or
            (Test-Path -LiteralPath (Join-Path $repositoryRoot "docs\handoffs\$_-development.md"))
        }
)
$violations = @()
if ($ids.Count -eq 0) {
    $violations += [pscustomobject]@{ Id = ''; Code = 'SESSION_DELIVERY_ID_MISSING'; Detail = $sessionPath }
}
$rows = foreach ($id in $ids) {
    $acceptance = Join-Path $repositoryRoot "docs\acceptance\$id.md"
    $handoff = Join-Path $repositoryRoot "docs\handoffs\$id-development.md"
    $acceptanceExists = Test-Path $acceptance -PathType Leaf
    $handoffExists = Test-Path $handoff -PathType Leaf
    $indexed = $session.Contains($id)
    if (-not $acceptanceExists) { $violations += [pscustomobject]@{ Id = $id; Code = 'ACCEPTANCE_MISSING'; Detail = $acceptance } }
    if (-not $handoffExists) { $violations += [pscustomobject]@{ Id = $id; Code = 'HANDOFF_MISSING'; Detail = $handoff } }
    if (-not $indexed) { $violations += [pscustomobject]@{ Id = $id; Code = 'SESSION_INDEX_MISSING'; Detail = $sessionPath } }
    if ($acceptanceExists) {
        $content = Get-Content -Raw $acceptance
        if ($content -notmatch '(?m)^##\s+目标\s*$') {
            $violations += [pscustomobject]@{ Id = $id; Code = 'ACCEPTANCE_SECTION_MISSING'; Detail = '## 目标' }
        }
        if ($content -notmatch '(?m)^##\s+.*验收条件.*$') {
            $violations += [pscustomobject]@{ Id = $id; Code = 'ACCEPTANCE_SECTION_MISSING'; Detail = '二级验收条件标题' }
        }
        if ($content -notmatch '(?m)^##\s+回滚\s*$') {
            $violations += [pscustomobject]@{ Id = $id; Code = 'ACCEPTANCE_SECTION_MISSING'; Detail = '## 回滚' }
        }
    }
    if ($handoffExists) {
        $content = Get-Content -Raw $handoff
        foreach ($word in @('实现范围','验证记录','回滚','风险')) { if (-not $content.Contains($word)) { $violations += [pscustomobject]@{ Id = $id; Code = 'HANDOFF_SECTION_MISSING'; Detail = $word } } }
    }
    [pscustomobject]@{ Id = $id; AcceptanceExists = $acceptanceExists; HandoffExists = $handoffExists; SessionIndexed = $indexed }
}

$reports = Get-ChildItem -LiteralPath $reportsPath -File | Sort-Object LastWriteTime -Descending | ForEach-Object {
    $content = Get-Content -Raw $_.FullName
    $conclusion = if ($content -match '(?im)^.*结论.*PASS') { 'PASS' } elseif ($content -match '(?im)^.*结论.*FAIL') { 'FAIL' } elseif ($content -match '(?im)^.*结论.*BLOCKED') { 'BLOCKED' } else { 'UNKNOWN' }
    [pscustomobject]@{ Name = $_.Name; LastWriteTime = $_.LastWriteTime.ToString('o'); Conclusion = $conclusion }
}
$pendingIds = @($ids | Where-Object { $id = $_; -not @($reports | Where-Object Name -like "$id-*").Count })
$rows | Export-Csv (Join-Path $EvidenceDirectory 'batches.csv') -NoTypeInformation -Encoding utf8
$reports | Export-Csv (Join-Path $EvidenceDirectory 'reports.csv') -NoTypeInformation -Encoding utf8
$violations | Export-Csv (Join-Path $EvidenceDirectory 'violations.csv') -NoTypeInformation -Encoding utf8
$result = if ($violations.Count -eq 0) { 'PASS_ACCEPTANCE_PACK' } else { 'FAIL_ACCEPTANCE_PACK' }
$summary = [ordered]@{
    capturedAt = (Get-Date).ToString('o')
    result = $result
    batchCount = $ids.Count
    acceptanceCount = @($rows | Where-Object AcceptanceExists).Count
    handoffCount = @($rows | Where-Object HandoffExists).Count
    indexedCount = @($rows | Where-Object SessionIndexed).Count
    reportCount = @($reports).Count
    latestReport = @($reports | Select-Object -First 1).Name
    violationCount = $violations.Count
    pendingIndependentAcceptance = ($pendingIds -join ', ')
}
$summary | ConvertTo-Json -Depth 5 | Out-File (Join-Path $EvidenceDirectory 'summary.json') -Encoding utf8
$summary | ConvertTo-Json -Depth 5
if ($violations.Count -gt 0) { exit 1 }
