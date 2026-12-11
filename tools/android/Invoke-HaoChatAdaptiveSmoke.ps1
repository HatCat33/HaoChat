[CmdletBinding()]
param(
    [string]$Serial,
    [string]$AndroidSdk,
    [string[]]$Profiles = @('compact-normal', 'compact-large', 'landscape-normal'),
    [switch]$AuditAccessibility
)

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'Resolve-HaoChatAndroidSdk.ps1')
if ([string]::IsNullOrWhiteSpace($AndroidSdk)) {
    $AndroidSdk = Resolve-HaoChatAndroidSdk
}
$repositoryRoot = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
$adb = Join-Path $AndroidSdk 'platform-tools\adb.exe'
$localDataRoot = if ($env:HAOCHAT_LOCAL_DATA_ROOT) { $env:HAOCHAT_LOCAL_DATA_ROOT } else { 'F:\HaoChat-LocalData' }
$evidenceRoot = Join-Path (Join-Path $localDataRoot 'test-results\android-adaptive') (Get-Date -Format 'yyyyMMdd-HHmmss')
$accessibilityAuditScript = Join-Path $PSScriptRoot 'Test-HaoChatUiAccessibility.ps1'
if (-not (Test-Path -LiteralPath $adb -PathType Leaf)) { throw "adb was not found: $adb" }

if (-not $Serial) {
    $devices = @(& $adb devices | Select-String '^\S+\s+device$' | ForEach-Object { ($_ -split '\s+')[0] })
    if ($devices.Count -ne 1) { throw 'Specify -Serial unless exactly one authorized device or emulator is connected.' }
    $Serial = $devices[0]
}

$profileMap = @{
    'compact-normal'   = @{ Size = '1080x2160'; Density = '440'; FontScale = '1.0'; Orientation = 'portrait' }
    'compact-medium'   = @{ Size = '1080x2160'; Density = '440'; FontScale = '1.3'; Orientation = 'portrait' }
    'compact-large'    = @{ Size = '1080x2160'; Density = '440'; FontScale = '1.5'; Orientation = 'portrait' }
    'compact-largest'  = @{ Size = '1080x2160'; Density = '440'; FontScale = '2.0'; Orientation = 'portrait' }
    # wm size is applied before rotation. Portrait dimensions therefore produce the intended landscape bounds.
    'landscape-normal' = @{ Size = '1080x2160'; Expected = '2160x1080'; Density = '440'; FontScale = '1.0'; Orientation = 'landscape' }
    'wide-normal'      = @{ Size = '1600x2560'; Expected = '2560x1600'; Density = '320'; FontScale = '1.0'; Orientation = 'landscape' }
}

New-Item -ItemType Directory -Path $evidenceRoot -Force | Out-Null
$originalSizeOutput = (& $adb -s $Serial shell wm size) -join "`n"
$originalDensityOutput = (& $adb -s $Serial shell wm density) -join "`n"
$originalSizeOverride = if ($originalSizeOutput -match 'Override size:\s*(\d+x\d+)') { $Matches[1] } else { $null }
$originalDensityOverride = if ($originalDensityOutput -match 'Override density:\s*(\d+)') { $Matches[1] } else { $null }
$originalFontScale = (& $adb -s $Serial shell settings get system font_scale).Trim()
$originalAccelerometerRotation = (& $adb -s $Serial shell settings get system accelerometer_rotation).Trim()
$originalUserRotation = (& $adb -s $Serial shell settings get system user_rotation).Trim()
$beforeState = [ordered]@{
    size = $originalSizeOutput
    density = $originalDensityOutput
    fontScale = $originalFontScale
    accelerometerRotation = $originalAccelerometerRotation
    userRotation = $originalUserRotation
}
$beforeState | ConvertTo-Json | Out-File -LiteralPath (Join-Path $evidenceRoot 'device-state-before.json') -Encoding utf8
$results = [System.Collections.Generic.List[object]]::new()
try {
    foreach ($profileName in $Profiles) {
        $profile = $profileMap[$profileName]
        if (-not $profile) { throw "Unknown adaptive profile: $profileName" }
        & $adb -s $Serial shell wm size $profile.Size | Out-Null
        & $adb -s $Serial shell wm density $profile.Density | Out-Null
        & $adb -s $Serial shell settings put system font_scale $profile.FontScale | Out-Null
        $rotation = if ($profile.Orientation -eq 'landscape') { '1' } else { '0' }
        & $adb -s $Serial shell settings put system accelerometer_rotation 0 | Out-Null
        & $adb -s $Serial shell settings put system user_rotation $rotation | Out-Null
        & $adb -s $Serial shell am force-stop com.haochat.mobile | Out-Null
        & $adb -s $Serial shell am start -W -n com.haochat.mobile/.MainActivity |
            Out-File -LiteralPath (Join-Path $evidenceRoot "$profileName-start.txt") -Encoding utf8
        Start-Sleep -Seconds 5
        $profileUiPath = Join-Path $evidenceRoot "$profileName-ui.xml"
        $captured = $false
        foreach ($attempt in 1..3) {
            & $adb -s $Serial shell rm -f /sdcard/haochat-adaptive.xml | Out-Null
            & $adb -s $Serial shell uiautomator dump /sdcard/haochat-adaptive.xml | Out-Null
            if ($LASTEXITCODE -eq 0) {
                & $adb -s $Serial pull /sdcard/haochat-adaptive.xml $profileUiPath | Out-Null
                if ($LASTEXITCODE -eq 0 -and (Test-Path -LiteralPath $profileUiPath -PathType Leaf) -and
                    (Get-Item -LiteralPath $profileUiPath).Length -gt 0) {
                    $captured = $true
                    break
                }
            }
            Start-Sleep -Seconds 3
        }
        if (-not $captured) { throw "$profileName UI hierarchy was not captured after three attempts" }
        & $adb -s $Serial exec-out screencap -p > (Join-Path $evidenceRoot "$profileName.png")
        [xml]$hierarchy = Get-Content -LiteralPath $profileUiPath -Raw
        $rootBounds = $hierarchy.hierarchy.node.bounds
        $expected = if ($profile.Expected) { $profile.Expected } else { $profile.Size }
        $expectedParts = $expected -split 'x'
        if ($rootBounds -ne "[0,0][$($expectedParts[0]),$($expectedParts[1])]") {
            throw "$profileName produced root bounds $rootBounds instead of $expected"
        }
        $auditResult = 'NOT_REQUESTED'
        $auditIssueCount = $null
        if ($AuditAccessibility) {
            $auditDirectory = Join-Path $evidenceRoot "$profileName-accessibility"
            & powershell.exe -NoProfile -ExecutionPolicy Bypass -File $accessibilityAuditScript `
                -UiXmlPath $profileUiPath `
                -DensityDpi ([int]$profile.Density) `
                -EvidenceDirectory $auditDirectory |
                Out-File -LiteralPath (Join-Path $evidenceRoot "$profileName-accessibility.log") -Encoding utf8
            if ($LASTEXITCODE -ne 0) { throw "$profileName accessibility audit failed" }
            $auditSummary = Get-Content -LiteralPath (Join-Path $auditDirectory 'summary.json') -Raw | ConvertFrom-Json
            $auditResult = $auditSummary.result
            $auditIssueCount = $auditSummary.issueCount
            if ($auditSummary.clippedInteractiveCount -gt 0) {
                $rootWidth = [int]$expectedParts[0]
                $rootHeight = [int]$expectedParts[1]
                $swipeX = [math]::Floor($rootWidth / 2)
                $swipeStartY = [math]::Floor($rootHeight * 0.8)
                $swipeEndY = [math]::Floor($rootHeight * 0.2)
                & $adb -s $Serial shell input swipe $swipeX $swipeStartY $swipeX $swipeEndY 600 | Out-Null
                Start-Sleep -Seconds 2
                $scrolledUiPath = Join-Path $evidenceRoot "$profileName-scrolled-ui.xml"
                $scrolledCaptured = $false
                foreach ($attempt in 1..3) {
                    & $adb -s $Serial shell rm -f /sdcard/haochat-adaptive-scrolled.xml | Out-Null
                    & $adb -s $Serial shell uiautomator dump /sdcard/haochat-adaptive-scrolled.xml | Out-Null
                    if ($LASTEXITCODE -eq 0) {
                        & $adb -s $Serial pull /sdcard/haochat-adaptive-scrolled.xml $scrolledUiPath | Out-Null
                        if ($LASTEXITCODE -eq 0 -and (Test-Path -LiteralPath $scrolledUiPath -PathType Leaf) -and
                            (Get-Item -LiteralPath $scrolledUiPath).Length -gt 0) {
                            $scrolledCaptured = $true
                            break
                        }
                    }
                    Start-Sleep -Seconds 3
                }
                if (-not $scrolledCaptured) { throw "$profileName scrolled UI hierarchy was not captured" }
                & $adb -s $Serial exec-out screencap -p > (Join-Path $evidenceRoot "$profileName-scrolled.png")
                $scrolledAuditDirectory = Join-Path $evidenceRoot "$profileName-scrolled-accessibility"
                & powershell.exe -NoProfile -ExecutionPolicy Bypass -File $accessibilityAuditScript `
                    -UiXmlPath $scrolledUiPath `
                    -DensityDpi ([int]$profile.Density) `
                    -EvidenceDirectory $scrolledAuditDirectory |
                    Out-File -LiteralPath (Join-Path $evidenceRoot "$profileName-scrolled-accessibility.log") -Encoding utf8
                if ($LASTEXITCODE -ne 0) { throw "$profileName scrolled accessibility audit failed" }
                $scrolledAuditSummary = Get-Content -LiteralPath (Join-Path $scrolledAuditDirectory 'summary.json') -Raw | ConvertFrom-Json
                if ($scrolledAuditSummary.clippedInteractiveCount -ge $auditSummary.clippedInteractiveCount) {
                    throw "$profileName scroll did not expose the clipped interactive controls"
                }
                $auditResult = "$auditResult+SCROLLED_$($scrolledAuditSummary.result)"
                $auditIssueCount += $scrolledAuditSummary.issueCount
            }
        }
        $results.Add([pscustomobject]@{
            Profile = $profileName
            RootBounds = $rootBounds
            DensityDpi = [int]$profile.Density
            FontScale = [decimal]$profile.FontScale
            Orientation = $profile.Orientation
            AccessibilityAudit = $auditResult
            AccessibilityIssues = $auditIssueCount
            Status = 'PASS'
        })
    }
} finally {
    if ($originalSizeOverride) {
        & $adb -s $Serial shell wm size $originalSizeOverride | Out-Null
    } else {
        & $adb -s $Serial shell wm size reset | Out-Null
    }
    if ($originalDensityOverride) {
        & $adb -s $Serial shell wm density $originalDensityOverride | Out-Null
    } else {
        & $adb -s $Serial shell wm density reset | Out-Null
    }
    if ($originalFontScale -and $originalFontScale -ne 'null') {
        & $adb -s $Serial shell settings put system font_scale $originalFontScale | Out-Null
    } else {
        & $adb -s $Serial shell settings delete system font_scale | Out-Null
    }
    if ($originalUserRotation -and $originalUserRotation -ne 'null') {
        & $adb -s $Serial shell settings put system user_rotation $originalUserRotation | Out-Null
    } else {
        & $adb -s $Serial shell settings delete system user_rotation | Out-Null
    }
    if ($originalAccelerometerRotation -and $originalAccelerometerRotation -ne 'null') {
        & $adb -s $Serial shell settings put system accelerometer_rotation $originalAccelerometerRotation | Out-Null
    } else {
        & $adb -s $Serial shell settings delete system accelerometer_rotation | Out-Null
    }
    & $adb -s $Serial shell rm -f /sdcard/haochat-adaptive.xml | Out-Null
    $afterState = [ordered]@{
        size = ((& $adb -s $Serial shell wm size) -join "`n")
        density = ((& $adb -s $Serial shell wm density) -join "`n")
        fontScale = (& $adb -s $Serial shell settings get system font_scale).Trim()
        accelerometerRotation = (& $adb -s $Serial shell settings get system accelerometer_rotation).Trim()
        userRotation = (& $adb -s $Serial shell settings get system user_rotation).Trim()
    }
    $afterState | ConvertTo-Json | Out-File -LiteralPath (Join-Path $evidenceRoot 'device-state-after.json') -Encoding utf8
    $stateRestored = $beforeState.size -eq $afterState.size -and
        $beforeState.density -eq $afterState.density -and
        $beforeState.fontScale -eq $afterState.fontScale -and
        $beforeState.accelerometerRotation -eq $afterState.accelerometerRotation -and
        $beforeState.userRotation -eq $afterState.userRotation
    [pscustomobject]@{ Restored = $stateRestored } |
        ConvertTo-Json | Out-File -LiteralPath (Join-Path $evidenceRoot 'device-state-restoration.json') -Encoding utf8
    if (-not $stateRestored) { Write-Error 'Device settings were not restored to their original values.' }
}

$results | Export-Csv -LiteralPath (Join-Path $evidenceRoot 'summary.csv') -NoTypeInformation -Encoding utf8
$results | Format-Table -AutoSize | Out-String | Out-File -LiteralPath (Join-Path $evidenceRoot 'summary.txt') -Encoding utf8
Write-Host "Evidence: $evidenceRoot"
