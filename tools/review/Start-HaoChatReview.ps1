param(
    [switch]$OpenBrowser,
    [switch]$CreateDemoAccounts,
    [switch]$EnableLocalReviewDeviceCode,
    [switch]$SkipVerify
)

$ErrorActionPreference = "Stop"
$projectRoot = "F:\HaoChat"
$javaHome = (Get-Content -LiteralPath (Join-Path $projectRoot ".tools\jdk21-home.txt") -Raw).Trim()
$java = Join-Path $javaHome "bin\java.exe"
$stateDirectory = Join-Path $projectRoot "target\user-review"
$pidPath = Join-Path $stateDirectory "haochat.pid"
$portPath = Join-Path $stateDirectory "haochat.port"
$logDirectory = 'F:\HaoChat-LocalData\user-review'
$stdoutPath = Join-Path $logDirectory "haochat.out.log"
$stderrPath = Join-Path $logDirectory "haochat.err.log"

function Test-DockerReady {
    $previousErrorActionPreference = $ErrorActionPreference
    try {
        $ErrorActionPreference = "SilentlyContinue"
        & docker info *> $null
        return $LASTEXITCODE -eq 0
    }
    finally {
        $ErrorActionPreference = $previousErrorActionPreference
    }
}

if (-not (Test-Path -LiteralPath $java)) {
    throw "项目自带的 JDK 21 不存在：$java"
}

$env:JAVA_HOME = $javaHome
$env:Path = "$javaHome\bin;$env:Path"
New-Item -ItemType Directory -Path $stateDirectory -Force | Out-Null
New-Item -ItemType Directory -Path $logDirectory -Force | Out-Null

if (Test-Path -LiteralPath $pidPath) {
    $existingPid = [int](Get-Content -LiteralPath $pidPath -Raw)
    $existingProcess = Get-Process -Id $existingPid -ErrorAction SilentlyContinue
    if ($existingProcess) {
        Stop-Process -Id $existingPid -Force
        $existingProcess.WaitForExit()
    }
    Remove-Item -LiteralPath $pidPath -Force
}

if (-not (Test-DockerReady)) {
    $dockerDesktop = "C:\Program Files\Docker\Docker\Docker Desktop.exe"
    if (Test-Path -LiteralPath $dockerDesktop) {
        Start-Process -FilePath $dockerDesktop -WindowStyle Hidden
    }
    $dockerReady = $false
    for ($attempt = 0; $attempt -lt 60; $attempt++) {
        Start-Sleep -Seconds 2
        if (Test-DockerReady) {
            $dockerReady = $true
            break
        }
    }
    if (-not $dockerReady) {
        throw "Docker Desktop 未就绪，请先启动 Docker Desktop 后重试。"
    }
}

Push-Location $projectRoot
try {
    docker compose up -d --wait
    if ($LASTEXITCODE -ne 0) {
        throw "PostgreSQL 或 Redis 启动失败。"
    }

    if (-not $SkipVerify) {
        $evidence = Join-Path $logDirectory (Get-Date -Format 'yyyyMMdd-HHmmss-fff')
        New-Item -ItemType Directory -Path $evidence -ErrorAction Stop | Out-Null
        & ".\mvnw.cmd" "-Dsurefire.reportsDirectory=$evidence\surefire" "-Djacoco.destFile=$evidence\jacoco.exec" `
            "-Djacoco.dataFile=$evidence\jacoco.exec" "-Dhaochat.coverageDirectory=$evidence\coverage" verify
        if ($LASTEXITCODE -ne 0) {
            throw "自动化测试未通过，审核环境未启动。"
        }
    }

    $applicationPort = 8080
    if (Get-NetTCPConnection -LocalPort $applicationPort -State Listen -ErrorAction SilentlyContinue) {
        $applicationPort = 18080
    }
    if (Get-NetTCPConnection -LocalPort $applicationPort -State Listen -ErrorAction SilentlyContinue) {
        throw "端口 8080 和 18080 均被占用，请关闭其中一个端口的程序后重试。"
    }

    $jar = Get-ChildItem -LiteralPath (Join-Path $projectRoot "target") -Filter "*.jar" |
        Where-Object { $_.Name -notmatch "\.original$" } |
        Sort-Object LastWriteTime -Descending |
        Select-Object -First 1
    if (-not $jar) {
        throw "未找到可运行的 HaoChat jar。"
    }

    $bootstrapTokenBytes = New-Object byte[] 32
    $bootstrapTokenGenerator = [Security.Cryptography.RandomNumberGenerator]::Create()
    try {
        $bootstrapTokenGenerator.GetBytes($bootstrapTokenBytes)
    }
    finally {
        $bootstrapTokenGenerator.Dispose()
    }
    $bootstrapToken = [Convert]::ToBase64String($bootstrapTokenBytes)
    $previousBootstrapToken = $env:HAOCHAT_BOOTSTRAP_TOKEN
    $previousLocalReviewDeviceCode = $env:HAOCHAT_LOCAL_REVIEW_DEVICE_CODE_ENABLED
    $env:HAOCHAT_BOOTSTRAP_TOKEN = $bootstrapToken
    $env:HAOCHAT_LOCAL_REVIEW_DEVICE_CODE_ENABLED = if ($CreateDemoAccounts -or $EnableLocalReviewDeviceCode) {
        "true"
    }
    else {
        "false"
    }
    $process = Start-Process `
        -FilePath $java `
        -ArgumentList "-Xms256m", "-Xmx1g", "-XX:MaxMetaspaceSize=384m", `
            "-XX:ErrorFile=$logDirectory\hs_err_pid%p.log", "-jar", $jar.FullName, "--server.port=$applicationPort" `
        -WorkingDirectory $projectRoot `
        -RedirectStandardOutput $stdoutPath `
        -RedirectStandardError $stderrPath `
        -WindowStyle Hidden `
        -PassThru
    if ($null -eq $previousBootstrapToken) {
        Remove-Item Env:HAOCHAT_BOOTSTRAP_TOKEN
    }
    else {
        $env:HAOCHAT_BOOTSTRAP_TOKEN = $previousBootstrapToken
    }
    if ($null -eq $previousLocalReviewDeviceCode) {
        Remove-Item Env:HAOCHAT_LOCAL_REVIEW_DEVICE_CODE_ENABLED
    }
    else {
        $env:HAOCHAT_LOCAL_REVIEW_DEVICE_CODE_ENABLED = $previousLocalReviewDeviceCode
    }
    Set-Content -LiteralPath $pidPath -Value $process.Id -Encoding ascii
    Set-Content -LiteralPath $portPath -Value $applicationPort -Encoding ascii

    $applicationPort = if (Test-Path -LiteralPath $portPath) {
        [int](Get-Content -LiteralPath $portPath -Raw)
    }
    else {
        8080
    }

    $healthy = $false
    for ($attempt = 0; $attempt -lt 60; $attempt++) {
        Start-Sleep -Seconds 1
        try {
            $health = Invoke-RestMethod -Uri "http://127.0.0.1:$applicationPort/actuator/health" -TimeoutSec 2
            if ($health.status -eq "UP") {
                $healthy = $true
                break
            }
        }
        catch {
        }
    }
    if (-not $healthy) {
        throw "HaoChat 未在 60 秒内健康启动，请查看 $stderrPath"
    }

    Write-Output "审核环境已就绪。"
    Write-Output "健康检查：http://127.0.0.1:$applicationPort/actuator/health"
    Write-Output "聊天页面：http://127.0.0.1:$applicationPort/chat"
    Write-Output "日志目录：$logDirectory"

    if ($CreateDemoAccounts) {
        $tenantCode = "demo-$((Get-Date).ToString('yyyyMMddHHmmss'))"
        $adminPassword = "Aa1!$([guid]::NewGuid().ToString('N'))"
        $memberPassword = "Bb2!$([guid]::NewGuid().ToString('N'))"
        $member2Password = "Cc3!$([guid]::NewGuid().ToString('N'))"
        $bootstrapBody = @{
            tenantCode = $tenantCode
            tenantName = "HaoChat 本地体验企业"
            username = "admin"
            displayName = "体验管理员"
            password = $adminPassword
        } | ConvertTo-Json
        $null = Invoke-RestMethod `
            -Method Post `
            -Uri "http://127.0.0.1:$applicationPort/api/v1/identity/bootstrap" `
            -Headers @{ "X-HaoChat-Bootstrap-Token" = $bootstrapToken } `
            -ContentType "application/json; charset=utf-8" `
            -Body ([System.Text.Encoding]::UTF8.GetBytes($bootstrapBody))
        $loginBody = @{
            tenantCode = $tenantCode
            username = "admin"
            password = $adminPassword
        } | ConvertTo-Json
        $login = Invoke-RestMethod `
            -Method Post `
            -Uri "http://127.0.0.1:$applicationPort/api/v1/identity/login" `
            -ContentType "application/json" `
            -Body $loginBody
        try {
            $null = Invoke-RestMethod `
                -Method Post `
                -Uri "http://127.0.0.1:$applicationPort/api/v1/admin/bootstrap/platform-operator" `
                -Headers @{ Authorization = "Bearer $($login.accessToken)"; "X-HaoChat-Bootstrap-Token" = $bootstrapToken } `
                -ContentType "application/json; charset=utf-8" `
                -Body ([System.Text.Encoding]::UTF8.GetBytes((@{ reason = "本地体验环境初始化" } | ConvertTo-Json)))
        }
        catch {
            $statusCode = [int]$_.Exception.Response.StatusCode
            if ($statusCode -ne 409) {
                throw
            }
            Write-Output "平台运营角色已初始化，本次体验企业保留企业管理员权限。"
        }
        $memberBody = @{
            username = "member"
            displayName = "体验成员"
            password = $memberPassword
        } | ConvertTo-Json
        $null = Invoke-RestMethod `
            -Method Post `
            -Uri "http://127.0.0.1:$applicationPort/api/v1/identity/users" `
            -Headers @{ Authorization = "Bearer $($login.accessToken)" } `
            -ContentType "application/json; charset=utf-8" `
            -Body ([System.Text.Encoding]::UTF8.GetBytes($memberBody))
        $member2Body = @{
            username = "member2"
            displayName = "体验成员二"
            password = $member2Password
        } | ConvertTo-Json
        $null = Invoke-RestMethod `
            -Method Post `
            -Uri "http://127.0.0.1:$applicationPort/api/v1/identity/users" `
            -Headers @{ Authorization = "Bearer $($login.accessToken)" } `
            -ContentType "application/json; charset=utf-8" `
            -Body ([System.Text.Encoding]::UTF8.GetBytes($member2Body))
        $demoAccountsPath = Join-Path $stateDirectory "demo-accounts.json"
        @{
            tenantCode = $tenantCode
            admin = @{ username = "admin"; password = $adminPassword }
            member = @{ username = "member"; password = $memberPassword }
            member2 = @{ username = "member2"; password = $member2Password }
            chatUrl = "http://127.0.0.1:$applicationPort/chat"
            createdAt = (Get-Date).ToString("o")
            warning = "仅用于本机审核，请勿复制到生产或发送给他人。"
        } | ConvertTo-Json -Depth 3 | Set-Content -LiteralPath $demoAccountsPath -Encoding utf8
        Write-Output "本地体验账号已创建：$demoAccountsPath"
        Write-Output "请分别使用 admin、member 和 member2 登录三个浏览器窗口体验群聊。"
    }

    if ($OpenBrowser) {
        Start-Process "http://127.0.0.1:$applicationPort/chat"
    }
}
finally {
    Pop-Location
}
