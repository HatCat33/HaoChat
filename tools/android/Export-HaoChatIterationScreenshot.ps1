[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)]
    [ValidateNotNullOrEmpty()]
    [string]$BatchId,

    [Parameter(Mandatory = $true)]
    [ValidateNotNullOrEmpty()]
    [string]$PageName,

    [string]$Serial,
    [string]$AndroidSdk,
    [string]$Notes = '',
    [string]$InstalledSourceRevision = '',
    [string]$DemandRoot = 'C:\Users\m1839\OneDrive\桌面\ch\我的公司\即时通讯软件'
)

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'Resolve-HaoChatAndroidSdk.ps1')

if ($BatchId -match '[\\/:*?"<>|]' -or $BatchId.Contains('..')) {
    throw 'BatchId may not contain path separators, reserved filename characters, or ..'
}
if ([string]::IsNullOrWhiteSpace($AndroidSdk)) {
    $AndroidSdk = Resolve-HaoChatAndroidSdk
}

$repositoryRoot = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
$adb = Join-Path $AndroidSdk 'platform-tools\adb.exe'
if (-not (Test-Path -LiteralPath $adb -PathType Leaf)) {
    throw "adb was not found: $adb"
}

if (-not $Serial) {
    $devices = @(
        & $adb devices |
            Select-String '^\S+\s+device$' |
            ForEach-Object { ($_ -split '\s+')[0] }
    )
    if ($devices.Count -ne 1) {
        throw 'Specify -Serial unless exactly one authorized device or emulator is connected.'
    }
    $Serial = $devices[0]
}

$deviceState = (& $adb -s $Serial get-state 2>&1 | Out-String).Trim()
if ($LASTEXITCODE -ne 0 -or $deviceState -ne 'device') {
    throw "Android device is not authorized and ready: $Serial ($deviceState)"
}

$packagePath = (& $adb -s $Serial shell pm path com.haochat.mobile 2>&1 | Out-String).Trim()
if ($LASTEXITCODE -ne 0 -or -not $packagePath.StartsWith('package:')) {
    throw "HaoChat is not installed on device $Serial."
}

$activityState = (& $adb -s $Serial shell dumpsys activity activities 2>&1 | Out-String)
$windowState = (& $adb -s $Serial shell dumpsys window windows 2>&1 | Out-String)
$isHaoChatForeground =
    $activityState -match 'mResumedActivity[^\r\n]*com\.haochat\.mobile' -or
    $activityState -match 'topResumedActivity[^\r\n]*com\.haochat\.mobile' -or
    $windowState -match 'mCurrentFocus[^\r\n]*com\.haochat\.mobile'
if (-not $isHaoChatForeground) {
    throw 'HaoChat is not the foreground application. Open the required HaoChat page before taking the screenshot.'
}

$packageDump = (& $adb -s $Serial shell dumpsys package com.haochat.mobile 2>&1 | Out-String)
$versionName = if ($packageDump -match 'versionName=([^\s]+)') { $Matches[1] } else { 'unknown' }
$versionCode = if ($packageDump -match 'versionCode=(\d+)') { $Matches[1] } else { 'unknown' }
$lastUpdateTime = if ($packageDump -match 'lastUpdateTime=([^\r\n]+)') { $Matches[1].Trim() } else { 'unknown' }
$manufacturer = (& $adb -s $Serial shell getprop ro.product.manufacturer | Out-String).Trim()
$model = (& $adb -s $Serial shell getprop ro.product.model | Out-String).Trim()
$androidVersion = (& $adb -s $Serial shell getprop ro.build.version.release | Out-String).Trim()
$apiLevel = (& $adb -s $Serial shell getprop ro.build.version.sdk | Out-String).Trim()

$gitRevision = (& git -C $repositoryRoot rev-parse HEAD | Out-String).Trim()
if ($LASTEXITCODE -ne 0) { throw 'Unable to read the HaoChat Git revision.' }
$gitStatus = @(& git -C $repositoryRoot status --porcelain)
$sourceRelation = if ([string]::IsNullOrWhiteSpace($InstalledSourceRevision)) {
    '未核验：不得表述为当前最新源码画面'
} elseif ($InstalledSourceRevision -eq $gitRevision) {
    '已声明安装自当前 Git HEAD'
} else {
    "安装来源 $InstalledSourceRevision，与当前 Git HEAD 不同"
}

$safePageName = $PageName.Trim()
foreach ($character in [System.IO.Path]::GetInvalidFileNameChars()) {
    $safePageName = $safePageName.Replace([string]$character, '-')
}
if ([string]::IsNullOrWhiteSpace($safePageName)) { $safePageName = '未命名页面' }

$batchDirectory = Join-Path (Join-Path (Join-Path $DemandRoot '图片') '迭代截图') $BatchId
New-Item -ItemType Directory -Path $batchDirectory -Force | Out-Null
$capturedAt = Get-Date
$timestamp = $capturedAt.ToString('yyyyMMdd-HHmmss')
$fileName = "$timestamp-$safePageName.png"
$outputPath = Join-Path $batchDirectory $fileName
$remotePath = "/sdcard/haochat-iteration-$timestamp.png"
$transferDirectory = 'F:\HaoChat-LocalData\android-screenshot-transfer'
New-Item -ItemType Directory -Path $transferDirectory -Force | Out-Null
$transferPath = Join-Path $transferDirectory "$timestamp-$([guid]::NewGuid().ToString('N')).png"

try {
    & $adb -s $Serial shell screencap -p $remotePath | Out-Null
    if ($LASTEXITCODE -ne 0) { throw 'Android screencap failed.' }
    & $adb -s $Serial pull $remotePath $transferPath | Out-Null
    if ($LASTEXITCODE -ne 0) { throw 'Unable to copy the screenshot from the Android device.' }
    Move-Item -LiteralPath $transferPath -Destination $outputPath -Force
} finally {
    & $adb -s $Serial shell rm -f $remotePath | Out-Null
    if (Test-Path -LiteralPath $transferPath -PathType Leaf) {
        Remove-Item -LiteralPath $transferPath -Force
    }
}

if (-not (Test-Path -LiteralPath $outputPath -PathType Leaf) -or (Get-Item -LiteralPath $outputPath).Length -lt 8) {
    throw 'The screenshot file is missing or empty.'
}
$signature = [System.IO.File]::ReadAllBytes($outputPath)[0..7]
$expectedSignature = [byte[]](137, 80, 78, 71, 13, 10, 26, 10)
if ((Compare-Object $signature $expectedSignature).Count -ne 0) {
    Remove-Item -LiteralPath $outputPath -Force
    throw 'The captured file is not a valid PNG screenshot.'
}

$manifestPath = Join-Path $batchDirectory 'screenshots.csv'
$existingRows = if (Test-Path -LiteralPath $manifestPath -PathType Leaf) {
    @(Import-Csv -LiteralPath $manifestPath)
} else {
    @()
}
$row = [pscustomobject][ordered]@{
    Page = $PageName
    File = $fileName
    CapturedAt = $capturedAt.ToString('yyyy-MM-dd HH:mm:ss zzz')
    DeviceSerial = $Serial
    Device = "$manufacturer $model"
    Android = "$androidVersion (API $apiLevel)"
    AppVersion = "$versionName ($versionCode)"
    AppLastUpdateTime = $lastUpdateTime
    GitRevision = $gitRevision
    GitDirtyFileCount = $gitStatus.Count
    InstalledSourceRevision = $InstalledSourceRevision
    SourceRelation = $sourceRelation
    Notes = $Notes
}
@($existingRows) + $row |
    Export-Csv -LiteralPath $manifestPath -NoTypeInformation -Encoding utf8

$rows = @(Import-Csv -LiteralPath $manifestPath)
$descriptionPath = Join-Path $batchDirectory '截图说明.md'
$lines = [System.Collections.Generic.List[string]]::new()
$lines.Add("# HaoChat Android 迭代截图：$BatchId")
$lines.Add('')
$lines.Add('- 本目录只保存 HaoChat 手机端页面截图，不代表 WorkBuddy 验收结论。')
$lines.Add("- 当前仓库 Git HEAD：``$gitRevision``。")
$lines.Add("- 当前工作区未提交文件数：$($gitStatus.Count)。")
$lines.Add("- 安装包与源码关系：$sourceRelation。")
$lines.Add('- 若安装来源未核验，本批图片只能用于界面参考，不得标记为最新源码实机效果。')
$lines.Add('- 本目录属于需求资料，不应复制进 Git 仓库。')
$lines.Add('')
$lines.Add('| 页面 | 截图 | 截图时间 | 设备与系统 | 应用版本 | 说明 |')
$lines.Add('|---|---|---|---|---|---|')
foreach ($item in $rows) {
    $page = ([string]$item.Page).Replace('|', '\|')
    $device = ("$($item.Device) / $($item.Android)").Replace('|', '\|')
    $appVersion = ([string]$item.AppVersion).Replace('|', '\|')
    $noteText = if ([string]::IsNullOrWhiteSpace([string]$item.Notes)) { '—' } else { [string]$item.Notes }
    $noteText = $noteText.Replace('|', '\|').Replace("`r", ' ').Replace("`n", ' ')
    $lines.Add("| $page | [$($item.File)](./$($item.File)) | $($item.CapturedAt) | $device | $appVersion | $noteText |")
}
$lines | Out-File -LiteralPath $descriptionPath -Encoding utf8

Write-Host "Screenshot: $outputPath"
Write-Host "Description: $descriptionPath"
Write-Host "Source relation: $sourceRelation"
