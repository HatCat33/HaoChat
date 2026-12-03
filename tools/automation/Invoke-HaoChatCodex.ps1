param(
    [string]$TriggerName = "Scheduled",
    [Nullable[datetime]]$FeatureCutoff,
    [Nullable[datetime]]$HardCutoff,
    [switch]$ValidateConfiguration
)

$ErrorActionPreference = "Stop"
$projectRoot = "F:\HaoChat"
$requirementsRoot = "C:\Users\m1839\OneDrive\桌面\ch\我的公司\即使通讯软件"
$promptPath = Join-Path $projectRoot "tools\automation\codex-orchestrator-prompt.md"
$stateDirectory = Join-Path $projectRoot "target\automation"
$mutex = [System.Threading.Mutex]::new($false, "Local\HaoChatCodexOrchestrator")
$hasLock = $false

function Resolve-CodexExecutable {
    $command = Get-Command codex.exe -ErrorAction SilentlyContinue
    if ($command -and (Test-Path -LiteralPath $command.Source)) {
        return $command.Source
    }

    $package = Get-AppxPackage -Name "OpenAI.Codex" -ErrorAction SilentlyContinue |
        Sort-Object Version -Descending |
        Select-Object -First 1
    if ($package) {
        $packagedExecutable = Join-Path $package.InstallLocation "app\resources\codex.exe"
        if (Test-Path -LiteralPath $packagedExecutable) {
            return $packagedExecutable
        }
    }

    $windowsApps = Join-Path $env:LOCALAPPDATA "Microsoft\WindowsApps\codex.exe"
    if (Test-Path -LiteralPath $windowsApps) {
        return $windowsApps
    }

    throw "未找到 Codex 命令行程序。请确认 Codex 桌面应用仍已安装，并重新运行任务注册脚本。"
}

try {
    $hasLock = $mutex.WaitOne(0)
    if (-not $hasLock) {
        exit 0
    }

    New-Item -ItemType Directory -Path $stateDirectory -Force | Out-Null
    $lastMessagePath = Join-Path $stateDirectory "latest-result.md"
    $codex = Resolve-CodexExecutable
    $javaHome = (Get-Content -LiteralPath (Join-Path $projectRoot ".tools\jdk21-home.txt") -Raw).Trim()

    if ($ValidateConfiguration) {
        $version = & $codex --version
        if ($LASTEXITCODE -ne 0) {
            throw "Codex 命令行程序存在但无法运行：$codex"
        }
        "CodexPath=$codex`nCodexVersion=$version`nValidatedAt=$(Get-Date -Format 'yyyy-MM-dd HH:mm:ss zzz')" |
            Set-Content -LiteralPath (Join-Path $stateDirectory "configuration-check.txt") -Encoding utf8
        exit 0
    }

    $env:JAVA_HOME = $javaHome
    $codexToolsDirectory = Split-Path -Parent $codex
    $env:Path = "$javaHome\bin;$codexToolsDirectory;$env:Path"
    $sessionPurpose = if ($TriggerName -eq "NightDevelop") { "夜间开发" } elseif ($TriggerName -eq "ManualFix") { "缺陷修复" } else { "验收协调" }
    $suggestedSessionName = "HaoChat-M1-$sessionPurpose-$(Get-Date -Format 'yyyyMMdd')"
    $basePrompt = Get-Content -LiteralPath $promptPath -Raw
    $round = 0
    $isNightDevelopment = $TriggerName -in @("NightDevelop", "ManualFix")
    $startedAt = Get-Date
    if ($isNightDevelopment) {
        $hasFeatureCutoff = $PSBoundParameters.ContainsKey("FeatureCutoff")
        $hasHardCutoff = $PSBoundParameters.ContainsKey("HardCutoff")
        $hasCustomWindow = $hasFeatureCutoff -or $hasHardCutoff
        if ($hasFeatureCutoff -ne $hasHardCutoff) {
            throw "自定义开发窗口必须同时提供 FeatureCutoff 和 HardCutoff。"
        }
        if ($hasCustomWindow) {
            $featureCutoff = [datetime]$FeatureCutoff
            $hardCutoff = [datetime]$HardCutoff
            if ($featureCutoff -le $startedAt -or $hardCutoff -le $featureCutoff) {
                throw "自定义开发窗口无效：新增功能截止必须晚于启动时间，硬截止必须晚于新增功能截止。"
            }
        }
        else {
            $nightDate = if ($startedAt.Hour -ge 12) { $startedAt.Date } else { $startedAt.Date.AddDays(-1) }
            $featureCutoff = $nightDate.AddDays(1).AddHours(3).AddMinutes(45)
            $hardCutoff = $nightDate.AddDays(1).AddHours(4).AddMinutes(30)
        }
    }

    do {
        $round++
        $now = Get-Date
        if ($isNightDevelopment -and $now -ge $hardCutoff) {
            break
        }

        $phase = if ($TriggerName -eq "ManualFix") {
            "缺陷修复：只处理最新 FAIL 报告中的阻断缺陷，完成修复、回归和 FIX 交接后停止；不得开始后续 EP 或扩大功能范围。"
        }
        elseif (-not $isNightDevelopment) {
            "验收协调"
        }
        elseif ($now -lt $featureCutoff) {
            "连续开发：完成当前闭环后继续下一个相邻 EP，不得因单个 EP 完成而退出。"
        }
        else {
            "统一收尾：禁止新增功能；关闭未完成入口，运行完整回归和真实体验验证，更新必要文档，并只生成一份整晚合并交接单。"
        }
        $remaining = if ($isNightDevelopment) { [Math]::Max(0, [int]($hardCutoff - $now).TotalMinutes) } else { 0 }
        $prompt = "会话建议名称：$suggestedSessionName`n`n" + $basePrompt +
            "`n`n本次触发来源：$TriggerName；本轮：$round；当前时间：$(Get-Date -Format 'yyyy-MM-dd HH:mm:ss zzz')；阶段：$phase" +
            $(if ($isNightDevelopment) {
                $windowNote = if ($hasCustomWindow) {
                    "用户已明确授权本次人工开发窗口；该运行授权不代表本次交付已经通过 WorkBuddy 验收，验收状态必须以本次交付对应的新报告为准。本次自定义截止覆盖基础提示中的 03:45/04:30 固定时间，不得因旧交接中的时间提前退出。新增功能截止：$($featureCutoff.ToString('yyyy-MM-dd HH:mm:ss'))；硬截止：$($hardCutoff.ToString('yyyy-MM-dd HH:mm:ss'))"
                }
                else {
                    "本次使用默认夜间窗口；新增功能截止：$($featureCutoff.ToString('yyyy-MM-dd HH:mm:ss'))；硬截止：$($hardCutoff.ToString('yyyy-MM-dd HH:mm:ss'))"
                }
                "；$windowNote；距离硬截止约 $remaining 分钟。读取 SESSION_HANDOFF 继续上一轮，不要重复已完成工作。"
            } else { "。" })
        $timestamp = Get-Date -Format "yyyyMMdd-HHmmss"
        $logPath = Join-Path $stateDirectory "codex-$timestamp-$TriggerName-round$round.log"

        Push-Location $projectRoot
        try {
            $previousErrorActionPreference = $ErrorActionPreference
            $ErrorActionPreference = "Continue"
            try {
                $prompt | & $codex exec `
                    -C $projectRoot `
                    --add-dir $requirementsRoot `
                    -s danger-full-access `
                    -c 'approval_policy="never"' `
                    --color never `
                    -o $lastMessagePath `
                    - 2>&1 | Tee-Object -FilePath $logPath
                $exitCode = $LASTEXITCODE
            }
            finally {
                $ErrorActionPreference = $previousErrorActionPreference
            }
        }
        finally {
            Pop-Location
        }

        if ($exitCode -ne 0) {
            throw "Codex 自动任务执行失败，退出码：$exitCode。日志：$logPath"
        }

        $result = if (Test-Path -LiteralPath $lastMessagePath) { Get-Content -LiteralPath $lastMessagePath -Raw } else { "" }
        $terminalStatus = if ($TriggerName -eq "ManualFix") {
            $result -match '(?m)^\s*`?(NIGHT_DELIVERED|WAIT_PRIOR_NIGHT_REVIEW|WAIT_WORKBUDDY|WAIT_BLOCKED_INPUT)\b'
        }
        elseif ($isNightDevelopment -and (Get-Date) -lt $featureCutoff) {
            # Before 03:45 a premature delivery/wait response must not waste the
            # remaining night. Only a real blocker or a prior-night review gate
            # may stop the outer loop.
            $result -match '(?m)^\s*`?(WAIT_PRIOR_NIGHT_REVIEW|WAIT_BLOCKED_INPUT)\b'
        }
        else {
            $result -match '(?m)^\s*`?(NIGHT_DELIVERED|WAIT_PRIOR_NIGHT_REVIEW|WAIT_WORKBUDDY|WAIT_BLOCKED_INPUT)\b'
        }
        if (-not $isNightDevelopment -or $terminalStatus) {
            break
        }
    } while ((Get-Date) -lt $hardCutoff)
}
catch {
    New-Item -ItemType Directory -Path $stateDirectory -Force | Out-Null
    "[$(Get-Date -Format 'yyyy-MM-dd HH:mm:ss zzz')] Trigger=$TriggerName" |
        Add-Content -LiteralPath (Join-Path $stateDirectory "orchestrator-errors.log")
    $_ | Out-String | Add-Content -LiteralPath (Join-Path $stateDirectory "orchestrator-errors.log")
    exit 1
}
finally {
    if ($hasLock) {
        $mutex.ReleaseMutex()
    }
    $mutex.Dispose()
}
