[CmdletBinding()]
param(
    [string]$Serial,
    [string]$AndroidSdk
)

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'Resolve-HaoChatAndroidSdk.ps1')
if ([string]::IsNullOrWhiteSpace($AndroidSdk)) {
    $AndroidSdk = Resolve-HaoChatAndroidSdk
}

$repositoryRoot = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
$adb = Join-Path $AndroidSdk 'platform-tools\adb.exe'
$localDataRoot = if ($env:HAOCHAT_LOCAL_DATA_ROOT) { $env:HAOCHAT_LOCAL_DATA_ROOT } else { 'F:\HaoChat-LocalData' }
$evidenceRoot = Join-Path (Join-Path $localDataRoot 'test-results\android-talkback') (Get-Date -Format 'yyyyMMdd-HHmmss')
New-Item -ItemType Directory -Path $evidenceRoot -Force | Out-Null

if (-not $Serial) {
    $devices = @(& $adb devices | Select-String '^emulator-\d+\s+device$' | ForEach-Object { ($_ -split '\s+')[0] })
    if ($devices.Count -ne 1) { throw 'Specify -Serial unless exactly one emulator is connected.' }
    $Serial = $devices[0]
}
if ($Serial -notmatch '^emulator-\d+$') { throw 'TalkBack probe is restricted to an Android emulator.' }

$talkBackPackage = 'com.google.android.marvin.talkback'
$talkBackService = "$talkBackPackage/.TalkBackService"
$packages = @(& $adb -s $Serial shell pm list packages)
$beforeEnabled = (& $adb -s $Serial shell settings get secure accessibility_enabled).Trim()
$beforeServices = (& $adb -s $Serial shell settings get secure enabled_accessibility_services).Trim()
$summary = [ordered]@{
    capturedAt = (Get-Date).ToString('o')
    serial = $Serial
    talkBackInstalled = [bool]($packages -match "package:$talkBackPackage")
    beforeAccessibilityEnabled = $beforeEnabled
    beforeEnabledServices = $beforeServices
    result = 'BLOCKED'
    detail = 'TalkBack package is not installed in this emulator image.'
}

try {
    if (-not $summary.talkBackInstalled) { return }

    & $adb -s $Serial shell settings put secure touch_exploration_granted_accessibility_services $talkBackService | Out-Null
    & $adb -s $Serial shell settings put secure enabled_accessibility_services $talkBackService | Out-Null
    & $adb -s $Serial shell settings put secure accessibility_enabled 1 | Out-Null
    Start-Sleep -Seconds 8
    $dump = @(& $adb -s $Serial shell dumpsys accessibility)
    $dump | Out-File -LiteralPath (Join-Path $evidenceRoot 'accessibility-dumpsys.txt') -Encoding utf8
    $bound = ($dump -join "`n") -match 'Bound services:\{Service\[label=TalkBack'
    $touchExploration = ($dump -join "`n") -match 'touchExplorationEnabled=true'
    $summary.result = if ($bound -and $touchExploration) { 'SUPPORTED_RUNTIME' } else { 'BLOCKED' }
    $summary.detail = if ($summary.result -eq 'SUPPORTED_RUNTIME') {
        'TalkBack bound and touch exploration enabled. Human listening-order review is still required.'
    } else {
        'TalkBack did not reach bound touch-exploration state.'
    }
} finally {
    if ([string]::IsNullOrWhiteSpace($beforeServices) -or $beforeServices -eq 'null') {
        & $adb -s $Serial shell settings delete secure enabled_accessibility_services | Out-Null
    } else {
        & $adb -s $Serial shell settings put secure enabled_accessibility_services $beforeServices | Out-Null
    }
    & $adb -s $Serial shell settings put secure accessibility_enabled $beforeEnabled | Out-Null
    & $adb -s $Serial shell settings delete secure touch_exploration_granted_accessibility_services | Out-Null
    & $adb -s $Serial shell settings delete secure touch_exploration_enabled | Out-Null
    $summary.afterAccessibilityEnabled = (& $adb -s $Serial shell settings get secure accessibility_enabled).Trim()
    $summary.afterEnabledServices = (& $adb -s $Serial shell settings get secure enabled_accessibility_services).Trim()
    $summary | ConvertTo-Json -Depth 3 | Out-File -LiteralPath (Join-Path $evidenceRoot 'summary.json') -Encoding utf8
    Write-Host "Evidence: $evidenceRoot"
}
