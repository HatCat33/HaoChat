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

$inputs = [ordered]@{
    Source = $SourceRoot
    Gradle = $BuildGradlePath
    DebugConfig = $DebugBuildConfigPath
    ReleaseConfig = $ReleaseBuildConfigPath
    DebugDex = $DebugBuildConfigDexPath
    ReleaseDex = $ReleaseDexPath
}
$missing = @()
$available = @{}
foreach ($inputName in $inputs.Keys) {
    $candidate = $inputs[$inputName]
    $pathType = if ($inputName -eq 'Source') { 'Container' } else { 'Leaf' }
    if ($candidate -and (Test-Path -LiteralPath $candidate -PathType $pathType)) {
        $available[$inputName] = (Resolve-Path -LiteralPath $candidate).Path
    } else {
        $missing += if ($candidate) { $candidate } else { $inputName }
    }
}
$findings = @()

function Add-Finding {
    param([string]$Code, [string]$Path, [int]$Line, [string]$Detail)
    $script:findings += [pscustomobject]@{ Code = $Code; Path = $Path; Line = $Line; Detail = $Detail }
}

$scanFiles = @()
if ($available.Source) {
    $scanFiles = @(Get-ChildItem -Recurse -File -LiteralPath $available.Source | Where-Object Extension -in @('.kt','.java','.kts','.xml','.properties'))
    if (-not $scanFiles.Count) { $missing += 'SourceFiles' }
}
if ($available.Gradle) { $scanFiles += Get-Item -LiteralPath $available.Gradle }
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
            if ($line -match $entry.Value) { Add-Finding $entry.Key $file.FullName $lineNumber '[redacted]' }
        }
    }
}

if ($available.Gradle) {
    $gradle = Get-Content -Raw -LiteralPath $available.Gradle
    if ($gradle -notmatch 'isMinifyEnabled\s*=\s*true') { Add-Finding 'RELEASE_MINIFY_DISABLED' $BuildGradlePath 0 'Release must enable R8.' }
    if ($gradle -notmatch 'isShrinkResources\s*=\s*true') { Add-Finding 'RELEASE_RESOURCE_SHRINK_DISABLED' $BuildGradlePath 0 'Release must shrink resources.' }
    if ($gradle -notmatch 'providers\.gradleProperty\("HAOCHAT_API_BASE_URL"\)') { Add-Finding 'DEBUG_API_OVERRIDE_MISSING' $BuildGradlePath 0 'Debug API override property is missing.' }
    if ($gradle -notmatch 'https://invalid\.local/') { Add-Finding 'RELEASE_INVALID_ENDPOINT_MISSING' $BuildGradlePath 0 'Release invalid HTTPS endpoint is missing.' }
}
$debugEndpointAllowed = $false
if ($available.DebugConfig) {
    $debugConfig = Get-Content -Raw -LiteralPath $available.DebugConfig
    $debugEndpoint = if ($debugConfig -match 'API_BASE_URL\s*=\s*"([^"]+)"') { $matches[1] } else { $null }
    if ($debugEndpoint) {
        $debugUri = $null
        if ([Uri]::TryCreate($debugEndpoint, [UriKind]::Absolute, [ref]$debugUri) -and $debugUri.Scheme -eq 'http') {
            $debugHost = $debugUri.Host
            $debugEndpointAllowed = !$debugUri.UserInfo -and !$debugUri.Query -and !$debugUri.Fragment -and (
                $debugHost -in @('127.0.0.1', 'localhost', '10.0.2.2') -or
                ($debugUri.HostNameType -eq [UriHostNameType]::IPv4 -and $debugHost -match '^(10\.|192\.168\.|172\.(1[6-9]|2[0-9]|3[01])\.)'))
        }
    }
    if (-not $debugEndpointAllowed) {
        Add-Finding 'DEBUG_BUILD_CONFIG_NOT_LOCAL_HTTP' $DebugBuildConfigPath 0 'Expected loopback, emulator, or RFC1918 Debug HTTP endpoint.'
    }
}
if ($available.ReleaseConfig) {
    $releaseConfig = Get-Content -Raw -LiteralPath $available.ReleaseConfig
    if ($releaseConfig -notmatch 'API_BASE_URL\s*=\s*"https://invalid\.local/"') { Add-Finding 'RELEASE_BUILD_CONFIG_ENDPOINT_INVALID' $ReleaseBuildConfigPath 0 'Expected invalid HTTPS endpoint.' }
    if ($releaseConfig -match '10\.0\.2\.2|127\.0\.0\.1|localhost') { Add-Finding 'RELEASE_BUILD_CONFIG_LOCAL_ENDPOINT' $ReleaseBuildConfigPath 0 $matches[0] }
}
if ($available.DebugDex -and $available.DebugConfig) {
    $debugDex = [Text.Encoding]::UTF8.GetString([IO.File]::ReadAllBytes($available.DebugDex))
    if ($debugEndpointAllowed -and -not $debugDex.Contains($debugEndpoint)) {
        Add-Finding 'DEBUG_DEX_ENDPOINT_MISMATCH' $DebugBuildConfigDexPath 0 'Debug DEX endpoint must match generated BuildConfig.'
    }
}
if ($available.ReleaseDex) {
    $releaseDex = [Text.Encoding]::UTF8.GetString([IO.File]::ReadAllBytes($available.ReleaseDex))
    if (-not $releaseDex.Contains('https://invalid.local/')) { Add-Finding 'RELEASE_DEX_INVALID_ENDPOINT_MISSING' $ReleaseDexPath 0 'Expected invalid HTTPS endpoint in Release DEX.' }
    foreach ($forbidden in @('http://10.0.2.2:8080/','http://127.0.0.1','http://localhost')) {
        if ($releaseDex.Contains($forbidden)) { Add-Finding 'RELEASE_DEX_LOCAL_ENDPOINT' $ReleaseDexPath 0 $forbidden }
    }
}
$result = if ($missing.Count) { 'BLOCKED_SECRET_LOGGING' } else { 'PASS_SECRET_LOGGING' }
if ($findings.Count -gt 0) { $result = 'FAIL_SECRET_LOGGING' }
ConvertTo-Json -InputObject @($findings) -Depth 5 | Out-File -LiteralPath (Join-Path $EvidenceDirectory 'findings.json') -Encoding utf8
$summary = [ordered]@{
    capturedAt = (Get-Date).ToString('o')
    result = $result
    findingCount = $findings.Count
    missingPaths = $missing
    scannedFileCount = $scanFiles.Count
    debugEndpointMatched = [bool]($available.DebugDex -and $debugEndpointAllowed -and $debugDex.Contains($debugEndpoint))
    releaseDexChecked = [bool]$available.ReleaseDex
}
$summary | ConvertTo-Json -Depth 5 | Out-File -LiteralPath (Join-Path $EvidenceDirectory 'summary.json') -Encoding utf8
$summary | ConvertTo-Json -Depth 5
if ($findings.Count -gt 0) { exit 1 }
if ($missing.Count -gt 0) { exit 2 }
