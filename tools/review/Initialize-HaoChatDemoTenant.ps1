[CmdletBinding()]
param(
    [string]$BaseUrl = 'http://127.0.0.1:8080',
    [string]$TenantCode = 'demo-1',
    [string]$TenantName = 'HaoChat 演示企业',
    [string]$AdminUsername = 'admin-x',
    [string]$MemberUsername = 'person-x',
    [string]$Password,
    [string]$BootstrapToken,
    [string]$OutputPath = 'F:\HaoChat\target\user-review\demo-1-accounts.json'
)

$ErrorActionPreference = 'Stop'
$BaseUrl = $BaseUrl.TrimEnd('/')

function Invoke-HaoChatJson {
    param(
        [ValidateSet('Get', 'Post', 'Put', 'Patch', 'Delete')][string]$Method,
        [string]$Path,
        [hashtable]$Headers = @{},
        [object]$Body
    )
    $arguments = @{
        Method = $Method
        Uri = "$BaseUrl$Path"
        Headers = $Headers
        ContentType = 'application/json; charset=utf-8'
        TimeoutSec = 30
    }
    if ($null -ne $Body) {
        $json = $Body | ConvertTo-Json -Depth 8 -Compress
        $arguments.Body = [Text.Encoding]::UTF8.GetBytes($json)
    }
    Invoke-RestMethod @arguments
}

function New-LocalPassword {
    $bytes = [byte[]]::new(24)
    [Security.Cryptography.RandomNumberGenerator]::Fill($bytes)
    "Demo1!$([Convert]::ToHexString($bytes))"
}

function Get-StatusCode {
    param([Management.Automation.ErrorRecord]$ErrorRecord)
    if ($null -eq $ErrorRecord.Exception.Response) { return $null }
    [int]$ErrorRecord.Exception.Response.StatusCode
}

$health = Invoke-RestMethod -Uri "$BaseUrl/actuator/health" -TimeoutSec 30
if ($health.status -ne 'UP') { throw "HaoChat is not healthy at $BaseUrl." }

if ([string]::IsNullOrWhiteSpace($Password)) { $Password = New-LocalPassword }
if ($Password.Length -lt 12) {
    throw 'HaoChat requires test passwords to contain at least 12 characters; weak password 123 is intentionally rejected.'
}

$loginBody = @{ tenantCode = $TenantCode; username = $AdminUsername; password = $Password }
$adminLogin = $null
try {
    $adminLogin = Invoke-HaoChatJson -Method Post -Path '/api/v1/identity/login' -Body $loginBody
}
catch {
    if ((Get-StatusCode $_) -ne 401) { throw }
    if ([string]::IsNullOrWhiteSpace($BootstrapToken)) {
        throw "Tenant $TenantCode does not exist or its local password differs. Supply the local bootstrap token to create it."
    }
    try {
        Invoke-HaoChatJson -Method Post -Path '/api/v1/identity/bootstrap' `
            -Headers @{ 'X-HaoChat-Bootstrap-Token' = $BootstrapToken } `
            -Body @{
                tenantCode = $TenantCode
                tenantName = $TenantName
                username = $AdminUsername
                displayName = '演示管理员'
                password = $Password
            } | Out-Null
    }
    catch {
        if ((Get-StatusCode $_) -ne 409) { throw }
    }
    $adminLogin = Invoke-HaoChatJson -Method Post -Path '/api/v1/identity/login' -Body $loginBody
}

$authorization = @{ Authorization = "Bearer $($adminLogin.accessToken)" }
$userResponse = Invoke-HaoChatJson -Method Get -Path '/api/v1/identity/lifecycle/users' -Headers $authorization
$users = @($userResponse | ForEach-Object { $_ })
$member = $users | Where-Object { $_.username -eq $MemberUsername } | Select-Object -First 1
if ($null -eq $member) {
    Invoke-HaoChatJson -Method Post -Path '/api/v1/identity/users' -Headers $authorization -Body @{
        username = $MemberUsername
        displayName = '演示成员'
        password = $Password
    } | Out-Null
}
elseif ($member.status -ne 'ACTIVE') {
    throw "Existing member $MemberUsername is not ACTIVE; manual review is required."
}

$userResponse = Invoke-HaoChatJson -Method Get -Path '/api/v1/identity/lifecycle/users' -Headers $authorization
$users = @($userResponse | ForEach-Object { $_ })
$admin = $users | Where-Object { $_.username -eq $AdminUsername } | Select-Object -First 1
$member = $users | Where-Object { $_.username -eq $MemberUsername } | Select-Object -First 1
if ($admin.role -ne 'TENANT_ADMIN' -or $member.role -ne 'MEMBER') {
    throw "Unexpected roles: admin=$($admin.role), member=$($member.role)."
}

foreach ($username in @($AdminUsername, $MemberUsername)) {
    $verified = Invoke-HaoChatJson -Method Post -Path '/api/v1/identity/login' -Body @{
        tenantCode = $TenantCode
        username = $username
        password = $Password
    }
    if ([string]::IsNullOrWhiteSpace($verified.accessToken)) { throw "Login verification failed for $username." }
}

$outputDirectory = Split-Path -Parent $OutputPath
New-Item -ItemType Directory -Path $outputDirectory -Force | Out-Null
[ordered]@{
    tenantCode = $TenantCode
    tenantName = $TenantName
    admin = [ordered]@{ username = $AdminUsername; displayName = '演示管理员'; role = 'TENANT_ADMIN'; password = $Password }
    member = [ordered]@{ username = $MemberUsername; displayName = '演示成员'; role = 'MEMBER'; password = $Password }
    apiBaseUrl = $BaseUrl
    createdOrVerifiedAt = (Get-Date).ToString('o')
    warning = '仅用于本机开发测试；此文件位于 Git 忽略目录，禁止复制到生产或提交。'
} | ConvertTo-Json -Depth 5 | Set-Content -LiteralPath $OutputPath -Encoding utf8

[ordered]@{
    result = 'PASS_DEMO_TENANT_READY'
    tenantCode = $TenantCode
    adminUsername = $AdminUsername
    adminRole = $admin.role
    memberUsername = $MemberUsername
    memberRole = $member.role
    accountFile = $OutputPath
} | ConvertTo-Json -Depth 3
