[CmdletBinding()]
param(
    [string]$SessionStorePath,
    [string]$FilePathsPath,
    [string]$RulesPath,
    [string]$ManifestPath,
    [string]$AppUiPath,
    [string]$EvidenceDirectory
)

$ErrorActionPreference = 'Stop'
$repositoryRoot = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
if (-not $SessionStorePath) { $SessionStorePath = Join-Path $repositoryRoot 'clients\android\app\src\main\kotlin\com\haochat\mobile\security\SecureSessionStore.kt' }
if (-not $FilePathsPath) { $FilePathsPath = Join-Path $repositoryRoot 'clients\android\app\src\main\res\xml\file_paths.xml' }
if (-not $RulesPath) { $RulesPath = Join-Path $repositoryRoot 'clients\android\app\src\main\res\xml\data_extraction_rules.xml' }
if (-not $ManifestPath) { $ManifestPath = Join-Path $repositoryRoot 'clients\android\app\src\main\AndroidManifest.xml' }
if (-not $AppUiPath) { $AppUiPath = Join-Path $repositoryRoot 'clients\android\app\src\main\kotlin\com\haochat\mobile\ui\FileTransferSupport.kt' }
if (-not $EvidenceDirectory) {
    $localDataRoot = if ($env:HAOCHAT_LOCAL_DATA_ROOT) { $env:HAOCHAT_LOCAL_DATA_ROOT } else { 'F:\HaoChat-LocalData' }
    $EvidenceDirectory = Join-Path (Join-Path $localDataRoot 'test-results\android-storage-security') (Get-Date -Format 'yyyyMMdd-HHmmss')
}
New-Item -ItemType Directory -Path $EvidenceDirectory -Force | Out-Null

$inputPaths = @($SessionStorePath, $FilePathsPath, $RulesPath, $ManifestPath, $AppUiPath)
$missing = @($inputPaths | Where-Object { -not (Test-Path -LiteralPath $_ -PathType Leaf) })
if ($missing.Count -gt 0) {
    $summary = [ordered]@{ capturedAt = (Get-Date).ToString('o'); result = 'BLOCKED_STORAGE_SECURITY'; missingPaths = $missing }
    $summary | ConvertTo-Json -Depth 5 | Out-File (Join-Path $EvidenceDirectory 'summary.json') -Encoding utf8
    $summary | ConvertTo-Json -Depth 5
    exit 2
}

$session = Get-Content -Raw -LiteralPath $SessionStorePath
$appUi = Get-Content -Raw -LiteralPath $AppUiPath
[xml]$filePaths = Get-Content -Raw -LiteralPath $FilePathsPath
[xml]$rules = Get-Content -Raw -LiteralPath $RulesPath
[xml]$manifest = Get-Content -Raw -LiteralPath $ManifestPath
$findings = @()
function Add-Finding { param([string]$Code, [string]$Detail); $script:findings += [pscustomobject]@{ Code = $Code; Detail = $Detail } }

if ($session -notmatch 'getSharedPreferences\("haochat_secure_session", Context\.MODE_PRIVATE\)') { Add-Finding 'SESSION_PREFERENCES_NOT_PRIVATE' 'Expected private dedicated session preferences.' }
if ($session -notmatch 'AES/GCM/NoPadding') { Add-Finding 'SESSION_CIPHER_INVALID' 'Expected AES/GCM/NoPadding.' }
if ($session -notmatch 'AndroidKeyStore') { Add-Finding 'SESSION_KEYSTORE_MISSING' 'Expected AndroidKeyStore.' }
if ($session -notmatch 'setRandomizedEncryptionRequired\(true\)') { Add-Finding 'SESSION_RANDOMIZATION_MISSING' 'Randomized encryption must be required.' }
if ($session -notmatch 'KEY_CIPHERTEXT\s*=\s*"ciphertext"' -or $session -notmatch 'KEY_IV\s*=\s*"iv"') { Add-Finding 'SESSION_STORAGE_KEYS_INVALID' 'Expected ciphertext and iv keys.' }
if ($session -match 'putString\([^\r\n]*(accessToken|refreshToken|password)') { Add-Finding 'PLAINTEXT_SECRET_PREFERENCE' $matches[0] }
if ($session -notmatch 'getOrElse\s*\{\s*clear\(\);\s*null\s*\}') { Add-Finding 'DECRYPT_FAILURE_NOT_CLEARED' 'Decryption failure must clear session.' }

$pathNodes = @($filePaths.paths.ChildNodes | Where-Object NodeType -eq 'Element')
if ($pathNodes.Count -ne 2) { Add-Finding 'FILE_PROVIDER_PATH_COUNT_INVALID' "Expected two reviewed paths, found $($pathNodes.Count)." }
$expectedPaths = @{
    controlled_files = 'controlled-files/'
    capture_files = 'captures/'
}
foreach ($node in $pathNodes) {
    $name = [string]$node.name
    if ($node.LocalName -ne 'cache-path' -or -not $expectedPaths.ContainsKey($name) -or
            [string]$node.path -ne $expectedPaths[$name]) {
        Add-Finding 'FILE_PROVIDER_PATH_TOO_BROAD' $node.OuterXml
    }
}
foreach ($sectionName in @('cloud-backup','device-transfer')) {
    $section = $rules.'data-extraction-rules'.$sectionName
    foreach ($domain in @('root','sharedpref','file','database','external')) {
        if (@($section.exclude | Where-Object { [string]$_.domain -eq $domain -and [string]$_.path -eq '.' }).Count -ne 1) { Add-Finding 'BACKUP_EXCLUSION_MISSING' "$sectionName/$domain" }
    }
}

$provider = @($manifest.manifest.application.provider | Where-Object { [string]$_.name -eq 'androidx.core.content.FileProvider' })
if ($provider.Count -ne 1) { Add-Finding 'FILE_PROVIDER_COUNT_INVALID' "Expected one FileProvider, found $($provider.Count)." }
else {
    if ([string]$provider[0].exported -ne 'false') { Add-Finding 'FILE_PROVIDER_EXPORTED' 'FileProvider must not be exported.' }
    if ([string]$provider[0].grantUriPermissions -ne 'true') { Add-Finding 'FILE_PROVIDER_GRANTS_DISABLED' 'Temporary URI grants are required.' }
    if ([string]$provider[0].authorities -ne '${applicationId}.files') { Add-Finding 'FILE_PROVIDER_AUTHORITY_INVALID' ([string]$provider[0].authorities) }
}
if ($appUi -notmatch 'File\(context\.cacheDir,\s*"controlled-files"\)') { Add-Finding 'CONTROLLED_CACHE_DIRECTORY_MISSING' 'Preview cache must use cacheDir/controlled-files.' }
if ($appUi -notmatch 'File\(context\.cacheDir,\s*"captures"\)') { Add-Finding 'CAPTURE_CACHE_DIRECTORY_MISSING' 'Camera capture cache must use cacheDir/captures.' }
if ($appUi -notmatch 'FileProvider\.getUriForFile\(context,\s*"\$\{context\.packageName\}\.files"') { Add-Finding 'FILE_PROVIDER_AUTHORITY_USE_INVALID' 'Runtime authority must match package.files.' }

$findings | ConvertTo-Json -Depth 5 | Out-File (Join-Path $EvidenceDirectory 'findings.json') -Encoding utf8
$result = if ($findings.Count -eq 0) { 'PASS_STORAGE_SECURITY' } else { 'FAIL_STORAGE_SECURITY' }
$summary = [ordered]@{ capturedAt = (Get-Date).ToString('o'); result = $result; findingCount = $findings.Count }
$summary | ConvertTo-Json -Depth 5 | Out-File (Join-Path $EvidenceDirectory 'summary.json') -Encoding utf8
$summary | ConvertTo-Json -Depth 5
if ($findings.Count -gt 0) { exit 1 }
