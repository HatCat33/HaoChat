[CmdletBinding()]
param(
    [switch]$FailOnWarning
)

$ErrorActionPreference = 'Stop'
$projectRoot = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
Push-Location $projectRoot
try {
    $auditArguments = @('-B', 'org.owasp:dependency-check-maven:check',
        '-Dformat=HTML', '-DfailBuildOnCVSS=9.0')
    if ($env:HAOCHAT_NVD_API_KEY) {
        $auditArguments += '-DnvdApiKeyEnvironmentVariable=HAOCHAT_NVD_API_KEY'
    }
    & .\mvnw.cmd @auditArguments 2>&1 |
        Tee-Object -FilePath 'target\dependency-audit.log'
    if ($LASTEXITCODE -ne 0 -and $FailOnWarning) { exit $LASTEXITCODE }
    if ($LASTEXITCODE -ne 0) {
        Write-Warning '依赖审计未完成。首次拉取 NVD 通常需要在 HAOCHAT_NVD_API_KEY 中配置官方 API Key；详情见 target\dependency-audit.log。'
    }
} finally {
    Pop-Location
}
