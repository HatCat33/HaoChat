[CmdletBinding()]
param()

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'Resolve-HaoChatDeliveryIds.ps1')
$root = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
$cases = @(
    @{ Session = "## HC-NIGHT-20261217-18-PRODUCT · 2026-12-18`r`n"; Expected = 'HC-NIGHT-20261217-18-PRODUCT' },
    @{ Session = "## HC-ABSENT-001`n## HC-ABSENT-001"; Expected = 'HC-ABSENT-001' },
    @{ Session = '旧交付 HC-NIGHT-20261209-ANDROID-UX67-UX90'; Expected = 'HC-NIGHT-20261209-ANDROID-UX67-UX90' },
    @{ Session = '上批报告 HC-NIGHT-20261216-17-ANDROID-ADMIN-RTC-UX-ACCEPTANCE-2026-12-17.md'; Expected = '' },
    @{ Session = '历史 HC-NIGHT-20261209-ANDROID-UX67-UX90-ACCEPTANCE-2026-12-09.md'; Expected = '' },
    @{ Session = '旧编号 HC-NIGHT-20261209-ANDROID-UX67-UX90-FIX01'; Expected = '' },
    @{ Session = '### HC-DOC-COLLAB-003'; Expected = '' },
    @{ Session = '## HC-NIGHT-123/other'; Expected = '' }
)
foreach ($case in $cases) {
    $ids = @(Resolve-HaoChatDeliveryIds -Session $case.Session -RepositoryRoot $root)
    if (($ids -join ',') -ne $case.Expected) { throw "Delivery ID mismatch: $($case.Session)" }
}
"PASS $($cases.Count) delivery index checks"

$reports = @(
    @{ Body = '- 最终结论：**BLOCKED**（其他检查 PASS）'; Result = 'BLOCKED' },
    @{ Body = "- 最终结论：FAIL`r`n- 之前结论：PASS"; Result = 'FAIL' },
    @{ Body = "## 结论`r`n`r`n**PASS**（仅限 FIX01）"; Result = 'PASS' },
    @{ Body = "- 最终结论：PASS`n- 最终结论：FAIL"; Result = 'UNKNOWN' },
    @{ Body = '- 最终结论：PASS / FAIL / BLOCKED'; Result = 'UNKNOWN' },
    @{ Body = '用例结论：PASS'; Result = 'UNKNOWN' },
    @{ Body = '- 最终结论：PASSING'; Result = 'UNKNOWN' },
    @{ Body = ''; Result = 'UNKNOWN' }
)
foreach ($case in $reports) {
    if ((Resolve-HaoChatConclusion -Content $case.Body) -ne $case.Result) {
        throw "Unexpected report interpretation: expected $($case.Result)"
    }
}
if ((Resolve-HaoChatReportId 'HC-ABC-001-FIX01-REVERIFY-2026-12-05.md') -ne 'HC-ABC-001-FIX01' -or
    (Resolve-HaoChatReportId 'HC-A-UX10-ACCEPTANCE-2026-12-10.md') -ne 'HC-A-UX10' -or
    (Resolve-HaoChatReportId 'ACCEPTANCE_REPORT_TEMPLATE.md') -or
    (Resolve-HaoChatReportId 'HC-ABC-001-ACCEPTANCE-2026-12-05.md.bak')) {
    throw 'Report filename recognition mismatch.'
}
"PASS $($reports.Count) conclusion checks and report filename boundaries"
