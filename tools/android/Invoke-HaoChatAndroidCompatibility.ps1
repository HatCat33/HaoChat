[CmdletBinding()]
param(
    [ValidateRange(26, 35)]
    [int[]]$ApiLevels = @(29, 34),
    [string]$AndroidSdk,
    [string]$ApkPath,
    [string]$AvdName,
    [switch]$SkipInstall,
    [switch]$KeepRunning,
    [switch]$AuditAccessibility,
    [switch]$ClearAppData
)

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'Resolve-HaoChatAndroidSdk.ps1')
if ([string]::IsNullOrWhiteSpace($AndroidSdk)) {
    $AndroidSdk = Resolve-HaoChatAndroidSdk -RequireEmulator -RequireSystemImages
}
$repositoryRoot = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
if (-not $ApkPath) {
    $ApkPath = Join-Path $repositoryRoot 'clients\android\app\build\outputs\apk\debug\app-debug.apk'
}
$adb = Join-Path $AndroidSdk 'platform-tools\adb.exe'
$emulator = Join-Path $AndroidSdk 'emulator\emulator.exe'
$accessibilityAuditScript = Join-Path $PSScriptRoot 'Test-HaoChatUiAccessibility.ps1'
$avdHome = Join-Path $env:USERPROFILE '.android\avd'
$localDataRoot = if ($env:HAOCHAT_LOCAL_DATA_ROOT) { $env:HAOCHAT_LOCAL_DATA_ROOT } else { 'F:\HaoChat-LocalData' }
$evidenceRoot = Join-Path (Join-Path $localDataRoot 'test-results\android-compatibility') (Get-Date -Format 'yyyyMMdd-HHmmss')

foreach ($required in @($adb, $emulator, $ApkPath)) {
    if (-not (Test-Path -LiteralPath $required -PathType Leaf)) {
        throw "Required file was not found: $required"
    }
}

New-Item -ItemType Directory -Path $evidenceRoot -Force | Out-Null
$results = [System.Collections.Generic.List[object]]::new()

foreach ($api in $ApiLevels) {
    $matching = if ($AvdName) {
        $candidate = Join-Path $avdHome "$AvdName.avd\config.ini"
        if ((Test-Path -LiteralPath $candidate -PathType Leaf) -and
            (Get-Content -LiteralPath $candidate -Raw) -match "(?m)^target\s*=\s*android-$api\s*$") {
            Get-Item -LiteralPath $candidate
        }
    } else {
        Get-ChildItem -LiteralPath $avdHome -Filter config.ini -File -Recurse -ErrorAction SilentlyContinue |
            Where-Object { (Get-Content -LiteralPath $_.FullName -Raw) -match "(?m)^target\s*=\s*android-$api\s*$" } |
            Sort-Object FullName |
            Select-Object -First 1
    }
    if (-not $matching) {
        $results.Add([pscustomobject]@{ Api = $api; Avd = $null; Status = 'BLOCKED'; Stage = 'AVD'; Detail = 'No configured AVD for installed image' })
        continue
    }

    $selectedAvdName = $matching.Directory.Name -replace '\.avd$', ''
    $before = @(& $adb devices | Select-String '^emulator-\d+\s+device' | ForEach-Object { ($_ -split '\s+')[0] })
    $process = Start-Process -FilePath $emulator -ArgumentList @('-avd', $selectedAvdName, '-no-snapshot-save', '-no-boot-anim') -PassThru -WindowStyle Hidden
    try {
        $serial = $null
        $deadline = (Get-Date).AddMinutes(4)
        while ((Get-Date) -lt $deadline -and -not $serial) {
            Start-Sleep -Seconds 2
            $current = @(& $adb devices | Select-String '^emulator-\d+\s+device' | ForEach-Object { ($_ -split '\s+')[0] })
            $serial = $current | Where-Object { $_ -notin $before } | Select-Object -First 1
        }
        if (-not $serial) {
            $results.Add([pscustomobject]@{ Api = $api; Avd = $selectedAvdName; Status = 'BLOCKED'; Stage = 'EMULATOR'; Detail = 'Emulator did not become available within four minutes' })
            continue
        }

        & $adb -s $serial wait-for-device | Out-Null
        $deadline = (Get-Date).AddMinutes(4)
        do {
            Start-Sleep -Seconds 2
            $boot = (& $adb -s $serial shell getprop sys.boot_completed).Trim()
        } while ($boot -ne '1' -and (Get-Date) -lt $deadline)
        if ($boot -ne '1') {
            $results.Add([pscustomobject]@{ Api = $api; Avd = $selectedAvdName; Status = 'BLOCKED'; Stage = 'BOOT'; Detail = 'Android did not report boot completion' })
            continue
        }

        $reportedApi = (& $adb -s $serial shell getprop ro.build.version.sdk).Trim()
        if ($reportedApi -ne "$api") { throw "AVD reported API $reportedApi instead of $api" }
        if (-not $SkipInstall) {
            & $adb -s $serial install -r $ApkPath | Tee-Object -FilePath (Join-Path $evidenceRoot "api-$api-install.txt") | Out-Null
            if ($LASTEXITCODE -ne 0) { throw 'APK installation failed' }
        }
        if ($ClearAppData) {
            if ($serial -notmatch '^emulator-\d+$') { throw 'ClearAppData is restricted to an Android emulator.' }
            & $adb -s $serial shell pm clear com.haochat.mobile |
                Tee-Object -FilePath (Join-Path $evidenceRoot "api-$api-clear-data.txt") | Out-Null
            if ($LASTEXITCODE -ne 0) { throw 'HaoChat app data could not be cleared' }
        }
        & $adb -s $serial logcat -c | Out-Null
        & $adb -s $serial shell am force-stop com.haochat.mobile | Out-Null
        & $adb -s $serial shell am start -W -n com.haochat.mobile/.MainActivity |
            Tee-Object -FilePath (Join-Path $evidenceRoot "api-$api-start.txt") | Out-Null
        Start-Sleep -Seconds 8
        $pidValue = (& $adb -s $serial shell pidof com.haochat.mobile).Trim()
        $pidValue | Out-File -LiteralPath (Join-Path $evidenceRoot "api-$api-pid.txt") -Encoding utf8
        if (-not $pidValue) { throw 'HaoChat process was not alive after launch' }
        & $adb -s $serial shell dumpsys activity activities |
            Out-File -LiteralPath (Join-Path $evidenceRoot "api-$api-activity.txt") -Encoding utf8
        $uiPath = Join-Path $evidenceRoot "api-$api-ui.xml"
        $captured = $false
        foreach ($attempt in 1..3) {
            & $adb -s $serial shell rm -f /sdcard/haochat-ui.xml | Out-Null
            & $adb -s $serial shell uiautomator dump /sdcard/haochat-ui.xml | Out-Null
            if ($LASTEXITCODE -eq 0) {
                & $adb -s $serial pull /sdcard/haochat-ui.xml $uiPath | Out-Null
                if ($LASTEXITCODE -eq 0 -and (Test-Path -LiteralPath $uiPath -PathType Leaf) -and
                    (Get-Item -LiteralPath $uiPath).Length -gt 0) {
                    $captured = $true
                    break
                }
            }
            Start-Sleep -Seconds 3
        }
        if (-not $captured) { throw 'UI hierarchy was not captured after three attempts' }
        $errors = @(& $adb -s $serial logcat -d -t 1200 AndroidRuntime:E ActivityManager:E '*:S')
        $errors | Out-File -LiteralPath (Join-Path $evidenceRoot "api-$api-errors.txt") -Encoding utf8
        if (($errors -join "`n") -match 'FATAL EXCEPTION.*com\.haochat\.mobile|Process: com\.haochat\.mobile|ANR in com\.haochat\.mobile') {
            throw 'HaoChat fatal exception or ANR was found in logcat'
        }
        & $adb -s $serial exec-out screencap -p > (Join-Path $evidenceRoot "api-$api-launch.png")
        $auditResult = 'NOT_REQUESTED'
        if ($AuditAccessibility) {
            $densityOutput = @(& $adb -s $serial shell wm density)
            $densityLine = $densityOutput | Where-Object { $_ -match 'Override density:\s*(\d+)' } | Select-Object -First 1
            if (-not $densityLine) { $densityLine = $densityOutput | Where-Object { $_ -match 'Physical density:\s*(\d+)' } | Select-Object -First 1 }
            if (-not $densityLine) { throw 'Unable to determine emulator density for UI audit' }
            $densityDpi = [int]([regex]::Match($densityLine, '(\d+)').Groups[1].Value)
            $auditDirectory = Join-Path $evidenceRoot "api-$api-accessibility"
            & powershell.exe -NoProfile -ExecutionPolicy Bypass -File $accessibilityAuditScript `
                -UiXmlPath $uiPath -DensityDpi $densityDpi -EvidenceDirectory $auditDirectory |
                Out-File -LiteralPath (Join-Path $evidenceRoot "api-$api-accessibility.log") -Encoding utf8
            if ($LASTEXITCODE -ne 0) { throw 'UI accessibility audit failed' }
            $auditResult = (Get-Content -LiteralPath (Join-Path $auditDirectory 'summary.json') -Raw | ConvertFrom-Json).result
        }
        $results.Add([pscustomobject]@{ Api = $api; Avd = $selectedAvdName; Status = 'PASS'; Stage = 'COMPLETE'; Detail = "Installed/launched; PID alive; UI captured; no product fatal/ANR; accessibility=$auditResult" })
    } catch {
        $results.Add([pscustomobject]@{ Api = $api; Avd = $selectedAvdName; Status = 'FAIL'; Stage = 'PRODUCT'; Detail = $_.Exception.Message })
    } finally {
        if (-not $KeepRunning) {
            if ($serial) { & $adb -s $serial emu kill | Out-Null }
            elseif (-not $process.HasExited) { Stop-Process -Id $process.Id -Force }
        }
    }
}

$results | Export-Csv -LiteralPath (Join-Path $evidenceRoot 'summary.csv') -NoTypeInformation -Encoding utf8
$results | ConvertTo-Json -Depth 4 | Out-File -LiteralPath (Join-Path $evidenceRoot 'summary.json') -Encoding utf8
$results | Format-Table -AutoSize | Tee-Object -FilePath (Join-Path $evidenceRoot 'summary.txt')
Write-Host "Evidence: $evidenceRoot"
if ($results.Status -contains 'FAIL') { exit 1 }
if ($results.Status -contains 'BLOCKED') { exit 2 }
