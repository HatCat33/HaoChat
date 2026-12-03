param(
    [switch]$StopDependencies
)

$ErrorActionPreference = "Stop"
$projectRoot = "F:\HaoChat"
$pidPath = Join-Path $projectRoot "target\user-review\haochat.pid"
$portPath = Join-Path $projectRoot "target\user-review\haochat.port"

if (Test-Path -LiteralPath $pidPath) {
    $applicationPid = [int](Get-Content -LiteralPath $pidPath -Raw)
    $process = Get-Process -Id $applicationPid -ErrorAction SilentlyContinue
    if ($process) {
        Stop-Process -Id $applicationPid
        $null = $process.WaitForExit(10000)
    }
    Remove-Item -LiteralPath $pidPath -Force
}

if (Test-Path -LiteralPath $portPath) {
    Remove-Item -LiteralPath $portPath -Force
}

if ($StopDependencies) {
    Push-Location $projectRoot
    try {
        docker compose stop
    }
    finally {
        Pop-Location
    }
}

Write-Output "HaoChat 审核进程已停止。"
