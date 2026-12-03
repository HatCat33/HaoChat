param(
    [switch]$StartNow
)

$ErrorActionPreference = "Stop"
$projectRoot = "F:\HaoChat"
$runner = Join-Path $projectRoot "tools\automation\Invoke-HaoChatCodex.ps1"
$powerShell = "$env:SystemRoot\System32\WindowsPowerShell\v1.0\powershell.exe"
$currentUser = [System.Security.Principal.WindowsIdentity]::GetCurrent().Name
$principal = New-ScheduledTaskPrincipal -UserId $currentUser -LogonType Interactive -RunLevel Limited
$settings = New-ScheduledTaskSettingsSet `
    -StartWhenAvailable `
    -WakeToRun `
    -AllowStartIfOnBatteries `
    -DontStopIfGoingOnBatteries `
    -MultipleInstances IgnoreNew `
    -ExecutionTimeLimit (New-TimeSpan -Hours 7)

function Register-HaoChatTask {
    param(
        [string]$TaskName,
        [string]$TriggerName,
        [Microsoft.Management.Infrastructure.CimInstance]$Trigger,
        [string]$Description
    )

    $arguments = "-NoProfile -NonInteractive -ExecutionPolicy Bypass -File `"$runner`" -TriggerName `"$TriggerName`""
    $action = New-ScheduledTaskAction -Execute $powerShell -Argument $arguments -WorkingDirectory $projectRoot
    Register-ScheduledTask `
        -TaskName $TaskName `
        -Action $action `
        -Trigger $Trigger `
        -Settings $settings `
        -Principal $principal `
        -Description $Description `
        -Force | Out-Null
}

$developmentTrigger = New-ScheduledTaskTrigger -Weekly -WeeksInterval 1 -DaysOfWeek Thursday, Saturday -At 22:00
$reconcileTrigger = New-ScheduledTaskTrigger -Weekly -WeeksInterval 1 -DaysOfWeek Friday, Sunday -At 07:15

Register-HaoChatTask `
    -TaskName "HaoChat-Codex-Develop" `
    -TriggerName "NightDevelop" `
    -Trigger $developmentTrigger `
    -Description "周四和周六 22:00 按验收状态修复或完成一个 HaoChat 夜间交付包；用户明确指令可随时人工启动，最晚次日 04:30 收尾。"

Register-HaoChatTask `
    -TaskName "HaoChat-Codex-Reconcile" `
    -TriggerName "AcceptanceReconcile" `
    -Trigger $reconcileTrigger `
    -Description "周五和周日 07:15 读取 WorkBuddy 和用户审核结果，自动修复、推进或等待。"

if ($StartNow) {
    Start-ScheduledTask -TaskName "HaoChat-Codex-Reconcile"
}

Get-ScheduledTask -TaskName "HaoChat-Codex-Develop", "HaoChat-Codex-Reconcile" |
    Select-Object TaskName, State
