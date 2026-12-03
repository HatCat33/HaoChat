param(
    [Parameter(Mandatory = $true)]
    [ValidateSet("通过", "返工", "调整")]
    [string]$Decision,

    [string]$Notes = "",

    [switch]$DoNotStartCodex
)

$ErrorActionPreference = "Stop"
$projectRoot = "F:\HaoChat"
$reportsDirectory = Join-Path $projectRoot "docs\reports"
$reviewDirectory = Join-Path $projectRoot "docs\user-reviews"
$latestPass = Get-ChildItem -LiteralPath $reportsDirectory -Filter "*.md" |
    Where-Object { $_.Name -ne "ACCEPTANCE_REPORT_TEMPLATE.md" } |
    Sort-Object LastWriteTime -Descending |
    Where-Object { (Get-Content -LiteralPath $_.FullName -Raw) -match '(?m)^- 最终结论：\*\*PASS\*\*|(?m)^- 最终结论：PASS\s*$' } |
    Select-Object -First 1

if (-not $latestPass) {
    throw "当前没有 WorkBuddy PASS 报告，不能提交用户审核。"
}
if ($Decision -ne "通过" -and [string]::IsNullOrWhiteSpace($Notes)) {
    throw "返工或调整必须填写 -Notes，说明需要修改的内容。"
}

New-Item -ItemType Directory -Path $reviewDirectory -Force | Out-Null
$timestamp = Get-Date -Format "yyyyMMdd-HHmmss"
$reviewPath = Join-Path $reviewDirectory "$($latestPass.BaseName)-USER-REVIEW-$timestamp.md"
$content = @"
# HaoChat 用户审核结论

- WorkBuddy 报告：`docs/reports/$($latestPass.Name)`
- 审核时间：$(Get-Date -Format "yyyy-MM-dd HH:mm:ss zzz")
- 用户结论：$Decision
- 审核意见：$Notes

本文件由用户审核脚本生成。Codex 可以读取但不得修改；如需变更结论，请生成新的用户审核记录。
"@
Set-Content -LiteralPath $reviewPath -Value $content -Encoding utf8
Write-Output "用户审核已记录：$reviewPath"

if (-not $DoNotStartCodex) {
    $task = Get-ScheduledTask -TaskName "HaoChat-Codex-Reconcile" -ErrorAction SilentlyContinue
    if ($task) {
        Start-ScheduledTask -TaskName "HaoChat-Codex-Reconcile"
        Write-Output "已触发 Codex 编排任务，无需再发送继续指令。"
    }
    else {
        Write-Warning "尚未找到 HaoChat-Codex-Reconcile 定时任务，请先运行注册脚本。"
    }
}
