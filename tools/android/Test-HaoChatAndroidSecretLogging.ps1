[CmdletBinding()]
param(
    [string]$SourceRoot,
    [string]$BuildGradlePath,
    [string]$DebugBuildConfigPath,
    [string]$ReleaseBuildConfigPath,
    [string]$DebugBuildConfigDexPath,
    [string]$ReleaseDexPath,
    [string]$EvidenceDirectory
)

$ErrorActionPreference = 'Stop'
$repositoryRoot = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
if (-not $SourceRoot) { $SourceRoot = Join-Path $repositoryRoot 'clients\android\app\src\main' }
if (-not $BuildGradlePath) { $BuildGradlePath = Join-Path $repositoryRoot 'clients\android\app\build.gradle.kts' }
if (-not $DebugBuildConfigPath) { $DebugBuildConfigPath = Join-Path $repositoryRoot 'clients\android\app\build\generated\source\buildConfig\debug\com\haochat\mobile\BuildConfig.java' }
if (-not $ReleaseBuildConfigPath) { $ReleaseBuildConfigPath = Join-Path $repositoryRoot 'clients\android\app\build\generated\source\buildConfig\release\com\haochat\mobile\BuildConfig.java' }
if (-not $DebugBuildConfigDexPath) {
    $debugDexCandidates = Get-ChildItem -Recurse -File (Join-Path $repositoryRoot 'clients\android\app\build\intermediates\project_dex_archive\debug') -Filter 'BuildConfig.dex' -ErrorAction SilentlyContinue
    if ($debugDexCandidates) {
        $generatedDebugConfig = Join-Path $repositoryRoot 'clients\android\app\build\generated\source\buildConfig\debug\com\haochat\mobile\BuildConfig.java'
        $generatedEndpoint = if (Test-Path -LiteralPath $generatedDebugConfig) {
            $generatedContent = Get-Content -Raw -LiteralPath $generatedDebugConfig
            if ($generatedContent -match 'API_BASE_URL\s*=\s*"([^"]+)"') { $matches[1] } else { $null }
        } else { $null }
        $DebugBuildConfigDexPath = @($debugDexCandidates | Where-Object {
            -not $generatedEndpoint -or [Text.Encoding]::UTF8.GetString([IO.File]::ReadAllBytes($_.FullName)).Contains($generatedEndpoint)
        } | Sort-Object LastWriteTime -Descending | Select-Object -First 1 -ExpandProperty FullName)
        if (-not $DebugBuildConfigDexPath) {
            $DebugBuildConfigDexPath = $debugDexCandidates | Sort-Object LastWriteTime -Descending | Select-Object -First 1 -ExpandProperty FullName
        }
    }
}

if (-not $ReleaseDexPath) { $ReleaseDexPath = Join-Path $repositoryRoot 'clients\android\app\build\intermediates\dex\release\minifyReleaseWithR8\classes.dex' }
if (-not $EvidenceDirectory) {
    $localDataRoot = if ($env:HAOCHAT_LOCAL_DATA_ROOT) { $env:HAOCHAT_LOCAL_DATA_ROOT } else { 'F:\HaoChat-LocalData' }
    $EvidenceDirectory = Join-Path (Join-Path $localDataRoot 'test-results\android-secret-logging') (Get-Date -Format 'yyyyMMdd-HHmmss')
}
New-Item -ItemType Directory -Path $EvidenceDirectory -Force | Out-Null

$requiredPaths = @($SourceRoot, $BuildGradlePath, $DebugBuildConfigPath, $ReleaseBuildConfigPath, $DebugBuildConfigDexPath, $ReleaseDexPath)
$missing = @($requiredPaths | Where-Object { -not $_ -or -not (Test-Path -LiteralPath $_) })
if ($missing.Count -gt 0) {
    $summary = [ordered]@{ capturedAt = (Get-Date).ToString('o'); result = 'BLOCKED_SECRET_LOGGING'; missingPaths = $missing }
    $summary | ConvertTo-Json -Depth 5 | Out-File (Join-Path $EvidenceDirectory 'summary.json') -Encoding utf8
    $summary | ConvertTo-Json -Depth 5
    exit 2
}

$SourceRoot = (Resolve-Path -LiteralPath $SourceRoot).Path
$BuildGradlePath = (Resolve-Path -LiteralPath $BuildGradlePath).Path
$DebugBuildConfigPath = (Resolve-Path -LiteralPath $DebugBuildConfigPath).Path
$ReleaseBuildConfigPath = (Resolve-Path -LiteralPath $ReleaseBuildConfigPath).Path
$DebugBuildConfigDexPath = (Resolve-Path -LiteralPath $DebugBuildConfigDexPath).Path
$ReleaseDexPath = (Resolve-Path -LiteralPath $ReleaseDexPath).Path
$findings = @()

function Add-Finding {
    param([string]$Code, [string]$Path, [int]$Line, [string]$Detail)
    $script:findings += [pscustomobject]@{ Code = $Code; Path = $Path; Line = $Line; Detail = $Detail }
}

$sourceFiles = @(Get-ChildItem -Recurse -File -LiteralPath $SourceRoot | Where-Object Extension -in @('.kt','.java','.kts','.xml','.properties'))
$scanFiles = @($sourceFiles) + @(Get-Item -LiteralPath $BuildGradlePath)
$logPattern = '(?i)(android\.util\.Log\s*\.|\bLog\s*\.[vdiewtf]\s*\(|\bprintln\s*\(|\bprintStackTrace\s*\(|System\.(out|err)\.|\bTimber\s*\.|java\.util\.logging)'
$secretPatterns = [ordered]@{
    'PRIVATE_KEY' = '-----BEGIN (RSA |EC |OPENSSH )?PRIVATE KEY-----'
    'AWS_ACCESS_KEY' = 'AKIA[0-9A-Z]{16}'
    'GOOGLE_API_KEY' = 'AIza[0-9A-Za-z_-]{30,}'
    'GITHUB_TOKEN' = 'gh[pousr]_[0-9A-Za-z]{30,}'
    'OPENAI_STYLE_KEY' = 'sk-[0-9A-Za-z]{20,}'
}

foreach ($file in $scanFiles) {
    $lineNumber = 0
    foreach ($line in Get-Content -LiteralPath $file.FullName) {
        $lineNumber++
        if ($file.Extension -in @('.kt','.java') -and $line -match $logPattern) {
            Add-Finding 'PRODUCTION_DEBUG_OUTPUT' $file.FullName $lineNumber $matches[0]
        }
        foreach ($entry in $secretPatterns.GetEnumerator()) {
            if ($line -match $entry.Value) { Add-Finding $entry.Key $file.FullName $lineNumber $matches[0] }
        }
    }
}

$gradle = Get-Content -Raw -LiteralPath $BuildGradlePath
if ($gradle -notmatch 'isMinifyEnabled\s*=\s*true') { Add-Finding 'RELEASE_MINIFY_DISABLED' $BuildGradlePath 0 'Release must enable R8.' }
if ($gradle -notmatch 'isShrinkResources\s*=\s*true') { Add-Finding 'RELEASE_RESOURCE_SHRINK_DISABLED' $BuildGradlePath 0 'Release must shrink resources.' }
if ($gradle -notmatch 'providers\.gradleProperty\("HAOCHAT_API_BASE_URL"\)') { Add-Finding 'DEBUG_API_OVERRIDE_MISSING' $BuildGradlePath 0 'Debug API override property is missing.' }
if ($gradle -notmatch 'https://invalid\.local/') { Add-Finding 'RELEASE_INVALID_ENDPOINT_MISSING' $BuildGradlePath 0 'Release invalid HTTPS endpoint is missing.' }

$debugConfig = Get-Content -Raw -LiteralPath $DebugBuildConfigPath
$releaseConfig = Get-Content -Raw -LiteralPath $ReleaseBuildConfigPath
$debugEndpoint = if ($debugConfig -match 'API_BASE_URL\s*=\s*"([^"]+)"') { $matches[1] } else { $null }
$debugEndpointAllowed = $false
if ($debugEndpoint) {
    $debugUri = $null
    if ([Uri]::TryCreate($debugEndpoint, [UriKind]::Absolute, [ref]$debugUri) -and $debugUri.Scheme -eq 'http') {
        $debugHost = $debugUri.Host
        $debugEndpointAllowed = $debugHost -in @('127.0.0.1', 'localhost', '10.0.2.2') -or
            $debugHost -match '^10\.' -or $debugHost -match '^192\.168\.' -or
            $debugHost -match '^172\.(1[6-9]|2[0-9]|3[01])\.'
    }
}
if (-not $debugEndpointAllowed) {
    Add-Finding 'DEBUG_BUILD_CONFIG_NOT_LOCAL_HTTP' $DebugBuildConfigPath 0 'Expected loopback, emulator, or RFC1918 Debug HTTP endpoint.'
}
if ($releaseConfig -notmatch 'API_BASE_URL\s*=\s*"https://invalid\.local/"') { Add-Finding 'RELEASE_BUILD_CONFIG_ENDPOINT_INVALID' $ReleaseBuildConfigPath 0 'Expected invalid HTTPS endpoint.' }
if ($releaseConfig -match '10\.0\.2\.2|127\.0\.0\.1|localhost') { Add-Finding 'RELEASE_BUILD_CONFIG_LOCAL_ENDPOINT' $ReleaseBuildConfigPath 0 $matches[0] }

$debugDex = [Text.Encoding]::UTF8.GetString([IO.File]::ReadAllBytes($DebugBuildConfigDexPath))
$releaseDex = [Text.Encoding]::UTF8.GetString([IO.File]::ReadAllBytes($ReleaseDexPath))
if ($debugEndpointAllowed -and -not $debugDex.Contains($debugEndpoint)) {
    Add-Finding 'DEBUG_DEX_ENDPOINT_MISMATCH' $DebugBuildConfigDexPath 0 'Debug DEX endpoint must match generated BuildConfig.'
}
if (-not $releaseDex.Contains('https://invalid.local/')) { Add-Finding 'RELEASE_DEX_INVALID_ENDPOINT_MISSING' $ReleaseDexPath 0 'Expected invalid HTTPS endpoint in Release DEX.' }
foreach ($forbidden in @('http://10.0.2.2:8080/','http://127.0.0.1','http://localhost')) {
    if ($releaseDex.Contains($forbidden)) { Add-Finding 'RELEASE_DEX_LOCAL_ENDPOINT' $ReleaseDexPath 0 $forbidden }
}
$result = 'PASS_SECRET_LOGGING'
if ($findings.Count -gt 0) { $result = 'FAIL_SECRET_LOGGING' }
$findings | ConvertTo-Json -Depth 5 | Out-File -LiteralPath (Join-Path $EvidenceDirectory 'findings.json') -Encoding utf8
$summary = [ordered]@{ result = $result; findingCount = $findings.Count }
$summary | ConvertTo-Json -Depth 5 | Out-File -LiteralPath (Join-Path $EvidenceDirectory 'summary.json') -Encoding utf8
$summary | ConvertTo-Json -Depth 5
if ($findings.Count -gt 0) { exit 1 }
