param([string]$Deadline = "2026-12-14T08:00:00+08:00")
$ErrorActionPreference = "Stop"
$projectRoot = "F:\HaoChat"
$requirementRoot = "C:\Users\m1839\OneDrive\桌面\ch\我的公司\即时通讯软件"
$runRoot = "F:\HaoChat-LocalData\iterations\2026-12-13-three-rounds"
$codex = "C:\Program Files\WindowsApps\OpenAI.Codex_26.1209.2770.0_x64__2p2nqsd0c76g0\app\resources\codex.exe"
New-Item -ItemType Directory -Force -Path $runRoot | Out-Null
$promptPath = Join-Path $runRoot "prompt.txt"
$logPath = Join-Path $runRoot "codex-cmd.log"
$finalPath = Join-Path $runRoot "codex-final.txt"
Get-Content -Raw -LiteralPath $promptPath | & $codex --search exec --dangerously-bypass-approvals-and-sandbox --color never -C $projectRoot --add-dir $requirementRoot --add-dir $runRoot -o $finalPath - 2>&1 | Tee-Object -FilePath $logPath
exit $LASTEXITCODE
