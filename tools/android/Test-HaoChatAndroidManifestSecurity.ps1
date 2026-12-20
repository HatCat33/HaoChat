[CmdletBinding()]
param(
    [string]$DebugManifestPath,
    [string]$ReleaseManifestPath,
    [string]$RulesPath,
    [string]$EvidenceDirectory
)

$ErrorActionPreference = 'Stop'
$repositoryRoot = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
if (-not $DebugManifestPath) { $DebugManifestPath = Join-Path $repositoryRoot 'clients\android\app\build\intermediates\merged_manifests\debug\processDebugManifest\AndroidManifest.xml' }
if (-not $ReleaseManifestPath) { $ReleaseManifestPath = Join-Path $repositoryRoot 'clients\android\app\build\intermediates\merged_manifests\release\processReleaseManifest\AndroidManifest.xml' }
if (-not $RulesPath) { $RulesPath = Join-Path $repositoryRoot 'clients\android\app\src\main\res\xml\data_extraction_rules.xml' }
if (-not $EvidenceDirectory) {
    $localDataRoot = if ($env:HAOCHAT_LOCAL_DATA_ROOT) { $env:HAOCHAT_LOCAL_DATA_ROOT } else { 'F:\HaoChat-LocalData' }
    $EvidenceDirectory = Join-Path (Join-Path $localDataRoot 'test-results\android-manifest-security') (Get-Date -Format 'yyyyMMdd-HHmmss')
}
New-Item -ItemType Directory -Path $EvidenceDirectory -Force | Out-Null

$inputPaths = @($DebugManifestPath, $ReleaseManifestPath, $RulesPath)
$missing = @($inputPaths | Where-Object { -not (Test-Path -LiteralPath $_ -PathType Leaf) })
if ($missing.Count -gt 0) {
    $blocked = [ordered]@{ capturedAt = (Get-Date).ToString('o'); result = 'BLOCKED_MANIFEST_SECURITY'; missingPaths = $missing }
    $blocked | ConvertTo-Json -Depth 5 | Out-File -LiteralPath (Join-Path $EvidenceDirectory 'summary.json') -Encoding utf8
    $blocked | ConvertTo-Json -Depth 5
    exit 2
}

$DebugManifestPath = (Resolve-Path -LiteralPath $DebugManifestPath).Path
$ReleaseManifestPath = (Resolve-Path -LiteralPath $ReleaseManifestPath).Path
$RulesPath = (Resolve-Path -LiteralPath $RulesPath).Path

$violations = @()
$permissionRows = @()
$componentRows = @()

$allowedPermissions = @(
    'android.permission.INTERNET',
    'android.permission.POST_NOTIFICATIONS',
    'android.permission.ACCESS_COARSE_LOCATION',
    'android.permission.ACCESS_FINE_LOCATION',
    'android.permission.WAKE_LOCK',
    'android.permission.ACCESS_NETWORK_STATE',
    'android.permission.RECEIVE_BOOT_COMPLETED',
    'android.permission.FOREGROUND_SERVICE',
    # HC-ANDROID-MEDIA-PERM-001. Voice notes and calls; camera is optional hardware.
    'android.permission.RECORD_AUDIO',
    'android.permission.CAMERA',
    'android.permission.MODIFY_AUDIO_SETTINGS',
    'android.permission.BLUETOOTH',
    'android.permission.BLUETOOTH_CONNECT',
    'com.haochat.mobile.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION'
)
$allowedExported = @{
    'com.haochat.mobile.MainActivity' = ''
    'androidx.compose.ui.tooling.PreviewActivity' = ''
    'androidx.work.impl.background.systemjob.SystemJobService' = 'android.permission.BIND_JOB_SERVICE'
    'androidx.work.impl.diagnostics.DiagnosticsReceiver' = 'android.permission.DUMP'
    'androidx.profileinstaller.ProfileInstallReceiver' = 'android.permission.DUMP'
}

function Add-Violation {
    param([string]$Variant, [string]$Code, [string]$Subject, [string]$Detail)
    $script:violations += [pscustomobject]@{
        Variant = $Variant
        Code = $Code
        Subject = $Subject
        Detail = $Detail
    }
}

function Read-Manifest {
    param([string]$Variant, [string]$Path)
    try { [xml]$document = Get-Content -LiteralPath $Path -Raw }
    catch {
        Add-Violation $Variant 'MANIFEST_PARSE_ERROR' $Path $_.Exception.Message
        return $null
    }
    if ($null -eq $document.manifest -or $null -eq $document.manifest.application) {
        Add-Violation $Variant 'MANIFEST_STRUCTURE_INVALID' $Path 'manifest/application is missing.'
        return $null
    }
    return $document
}

function Test-Manifest {
    param([string]$Variant, [xml]$Document, [string]$ExpectedCleartext)
    if ($null -eq $Document) { return }
    $manifest = $Document.manifest
    $application = $manifest.application
    if ([string]$manifest.package -ne 'com.haochat.mobile') {
        Add-Violation $Variant 'PACKAGE_MISMATCH' ([string]$manifest.package) 'Expected com.haochat.mobile.'
    }
    if ([string]$manifest.'uses-sdk'.minSdkVersion -ne '26') {
        Add-Violation $Variant 'MIN_SDK_MISMATCH' ([string]$manifest.'uses-sdk'.minSdkVersion) 'Expected minSdk 26.'
    }
    if ([string]$manifest.'uses-sdk'.targetSdkVersion -ne '35') {
        Add-Violation $Variant 'TARGET_SDK_MISMATCH' ([string]$manifest.'uses-sdk'.targetSdkVersion) 'Expected targetSdk 35.'
    }

    $manifestPermissions = @($manifest.SelectNodes("./uses-permission | ./uses-permission-sdk-23 | ./uses-permission-sdk-m"))
    foreach ($permission in $manifestPermissions) {
        $name = [string]$permission.name
        $allowed = $allowedPermissions -ccontains $name
        if ($permission.LocalName -ne 'uses-permission') {
            Add-Violation $Variant 'UNAPPROVED_PERMISSION_VARIANT' $name 'Only normal uses-permission declarations were reviewed.'
        }
        if ($name -ceq 'android.permission.BLUETOOTH' -and [string]$permission.maxSdkVersion -cne '30') {
            Add-Violation $Variant 'BLUETOOTH_SCOPE_INVALID' $name 'Legacy Bluetooth must end at API 30.'
        }
        $script:permissionRows += [pscustomobject]@{ Variant = $Variant; Permission = $name; Allowed = $allowed }
        if (-not $allowed) { Add-Violation $Variant 'UNAPPROVED_PERMISSION' $name 'Permission is not in the reviewed allowlist.' }
    }
    foreach ($required in $allowedPermissions) {
        $count = @($manifestPermissions | Where-Object { [string]$_.name -eq $required }).Count
        if ($count -ne 1) { Add-Violation $Variant 'REQUIRED_PERMISSION_COUNT_INVALID' $required 'Expected exactly one reviewed baseline permission.' }
    }

    $camera = @($manifest.'uses-feature' | Where-Object { [string]$_.name -ceq 'android.hardware.camera' })
    if ($camera.Count -ne 1 -or [string]$camera[0].required -cne 'false') {
        Add-Violation $Variant 'CAMERA_NOT_OPTIONAL' 'android.hardware.camera' 'Chat must remain installable without a camera.'
    }
    foreach ($feature in $manifest.'uses-feature') {
        if ([string]$feature.name -like 'android.hardware.camera.*' -and [string]$feature.required -cne 'false') {
            Add-Violation $Variant 'CAMERA_NOT_OPTIONAL' ([string]$feature.name) 'No mandatory camera features.'
        }
    }
    $signaturePermission = @($manifest.permission | Where-Object {
        [string]$_.name -eq 'com.haochat.mobile.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION' -and
        [string]$_.protectionLevel -eq 'signature'
    })
    if ($signaturePermission.Count -ne 1) {
        Add-Violation $Variant 'SIGNATURE_PERMISSION_INVALID' 'DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION' 'Expected one signature-protected declaration.'
    }

    if ([string]$application.allowBackup -ne 'false') { Add-Violation $Variant 'BACKUP_NOT_DISABLED' 'application' 'allowBackup must be false.' }
    if ([string]$application.fullBackupContent -ne 'false') { Add-Violation $Variant 'LEGACY_BACKUP_NOT_DISABLED' 'application' 'fullBackupContent must be false.' }
    if ([string]$application.dataExtractionRules -ne '@xml/data_extraction_rules') { Add-Violation $Variant 'DATA_EXTRACTION_RULES_MISSING' 'application' 'Expected @xml/data_extraction_rules.' }
    if ([string]$application.usesCleartextTraffic -ne $ExpectedCleartext) {
        Add-Violation $Variant 'CLEARTEXT_POLICY_MISMATCH' 'application' "Expected usesCleartextTraffic=$ExpectedCleartext."
    }

    $mergedComponents = @(
        @($application.activity) + @($application.'activity-alias') +
        @($application.service) + @($application.receiver) + @($application.provider)
    ) | Where-Object { $null -ne $_ }
    foreach ($component in $mergedComponents) {
        $type = $component.LocalName
        $name = [string]$component.name
        $exported = [string]$component.exported
        $permission = [string]$component.permission
        $authorities = [string]$component.authorities
        $script:componentRows += [pscustomobject]@{
            Variant = $Variant
            Type = $type
            Name = $name
            Exported = $exported
            Permission = $permission
            Authorities = $authorities
        }
        if ($exported -notin @('true','false')) {
            Add-Violation $Variant 'EXPORTED_NOT_EXPLICIT' "$type/$name" 'Every merged component must explicitly declare exported.'
            continue
        }
        if ($exported -eq 'true') {
            if (-not $allowedExported.ContainsKey($name)) {
                Add-Violation $Variant 'UNAPPROVED_EXPORTED_COMPONENT' "$type/$name" 'Exported component is not in the reviewed allowlist.'
            } else {
                $expectedPermission = [string]$allowedExported[$name]
                if ($permission -ne $expectedPermission) {
                    Add-Violation $Variant 'EXPORTED_COMPONENT_PERMISSION_MISMATCH' "$type/$name" "Expected permission '$expectedPermission'."
                }
                if ($name -eq 'androidx.compose.ui.tooling.PreviewActivity' -and $Variant -ne 'Debug') {
                    Add-Violation $Variant 'DEBUG_COMPONENT_IN_RELEASE' "$type/$name" 'PreviewActivity is allowed only in Debug.'
                }
            }
        }
        if ($name -eq 'androidx.core.content.FileProvider') {
            if ($exported -ne 'false') { Add-Violation $Variant 'FILE_PROVIDER_EXPORTED' $name 'FileProvider must not be exported.' }
            if ([string]$component.grantUriPermissions -ne 'true') { Add-Violation $Variant 'FILE_PROVIDER_URI_GRANT_DISABLED' $name 'Temporary URI grants are required.' }
            if ($authorities -ne 'com.haochat.mobile.files') { Add-Violation $Variant 'FILE_PROVIDER_AUTHORITY_MISMATCH' $authorities 'Unexpected FileProvider authority.' }
        }
    }

    $mainActivity = @($mergedComponents | Where-Object { [string]$_.name -eq 'com.haochat.mobile.MainActivity' })
    if ($mainActivity.Count -ne 1) {
        Add-Violation $Variant 'MAIN_ACTIVITY_COUNT_INVALID' 'com.haochat.mobile.MainActivity' 'Expected exactly one MainActivity.'
    } else {
        $actions = @($mainActivity[0].'intent-filter'.action | ForEach-Object { [string]$_.name })
        $categories = @($mainActivity[0].'intent-filter'.category | ForEach-Object { [string]$_.name })
        if ($actions -notcontains 'android.intent.action.MAIN' -or $categories -notcontains 'android.intent.category.LAUNCHER') {
            Add-Violation $Variant 'MAIN_ACTIVITY_FILTER_INVALID' 'com.haochat.mobile.MainActivity' 'Launcher MAIN action/category is required.'
        }
    }
}

$debugDocument = Read-Manifest 'Debug' $DebugManifestPath
$releaseDocument = Read-Manifest 'Release' $ReleaseManifestPath
Test-Manifest 'Debug' $debugDocument 'true'
Test-Manifest 'Release' $releaseDocument 'false'

try {
    [xml]$rules = Get-Content -LiteralPath $RulesPath -Raw
    foreach ($sectionName in @('cloud-backup','device-transfer')) {
        $section = $rules.'data-extraction-rules'.$sectionName
        if ($null -eq $section) {
            Add-Violation 'Shared' 'DATA_EXTRACTION_SECTION_MISSING' $sectionName 'Required extraction section is missing.'
            continue
        }
        foreach ($domain in @('root','sharedpref','file','database','external')) {
            $matches = @($section.exclude | Where-Object { [string]$_.domain -eq $domain -and [string]$_.path -eq '.' })
            if ($matches.Count -ne 1) {
                Add-Violation 'Shared' 'DATA_EXTRACTION_EXCLUSION_MISSING' "$sectionName/$domain" 'Expected one full-domain exclusion.'
            }
        }
    }
} catch {
    Add-Violation 'Shared' 'DATA_EXTRACTION_PARSE_ERROR' $RulesPath $_.Exception.Message
}

@($permissionRows) | Sort-Object Variant, Permission | Export-Csv -LiteralPath (Join-Path $EvidenceDirectory 'permissions.csv') -NoTypeInformation -Encoding utf8
@($componentRows) | Sort-Object Variant, Type, Name | Export-Csv -LiteralPath (Join-Path $EvidenceDirectory 'components.csv') -NoTypeInformation -Encoding utf8
@($violations) | Export-Csv -LiteralPath (Join-Path $EvidenceDirectory 'violations.csv') -NoTypeInformation -Encoding utf8
$result = if ($violations.Count -eq 0) { 'PASS_MANIFEST_SECURITY' } else { 'FAIL_MANIFEST_SECURITY' }
$summary = [ordered]@{
    capturedAt = (Get-Date).ToString('o')
    result = $result
    debugManifestPath = $DebugManifestPath
    releaseManifestPath = $ReleaseManifestPath
    rulesPath = $RulesPath
    permissionRowCount = $permissionRows.Count
    componentRowCount = $componentRows.Count
    violationCount = $violations.Count
}
$summary | ConvertTo-Json -Depth 5 | Out-File -LiteralPath (Join-Path $EvidenceDirectory 'summary.json') -Encoding utf8
$summary | ConvertTo-Json -Depth 5
Write-Host "Evidence: $EvidenceDirectory"
if ($violations.Count -gt 0) { exit 1 }
