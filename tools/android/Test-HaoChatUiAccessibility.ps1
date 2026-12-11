[CmdletBinding(DefaultParameterSetName = 'Device')]
param(
    [Parameter(ParameterSetName = 'Device')]
    [string]$Serial,
    [Parameter(ParameterSetName = 'Device')]
    [string]$AndroidSdk,
    [Parameter(Mandatory, ParameterSetName = 'Xml')]
    [string]$UiXmlPath,
    [Parameter(Mandatory, ParameterSetName = 'Xml')]
    [ValidateRange(1, 2000)]
    [int]$DensityDpi,
    [string[]]$RequiredText = @(),
    [string]$EvidenceDirectory
)

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'Resolve-HaoChatAndroidSdk.ps1')

function Get-NodeLabel {
    param([Parameter(Mandatory)][System.Xml.XmlElement]$Node)

    $parts = [System.Collections.Generic.List[string]]::new()
    foreach ($value in @($Node.GetAttribute('text'), $Node.GetAttribute('content-desc'))) {
        if (-not [string]::IsNullOrWhiteSpace($value)) { $parts.Add($value.Trim()) }
    }
    foreach ($child in $Node.SelectNodes('.//node')) {
        foreach ($value in @($child.GetAttribute('text'), $child.GetAttribute('content-desc'))) {
            if (-not [string]::IsNullOrWhiteSpace($value)) { $parts.Add($value.Trim()) }
        }
    }
    return ($parts | Select-Object -Unique) -join ' / '
}

function Convert-Bounds {
    param(
        [Parameter(Mandatory)][string]$Bounds,
        [Parameter(Mandatory)][int]$Density
    )

    $match = [regex]::Match($Bounds, '^\[(\d+),(\d+)\]\[(\d+),(\d+)\]$')
    if (-not $match.Success) { throw "Unsupported bounds value: $Bounds" }
    $left = [int]$match.Groups[1].Value
    $top = [int]$match.Groups[2].Value
    $right = [int]$match.Groups[3].Value
    $bottom = [int]$match.Groups[4].Value
    [pscustomobject]@{
        Left = $left
        Top = $top
        Right = $right
        Bottom = $bottom
        WidthPx = $right - $left
        HeightPx = $bottom - $top
        WidthDp = [math]::Round((($right - $left) * 160.0 / $Density), 1)
        HeightDp = [math]::Round((($bottom - $top) * 160.0 / $Density), 1)
    }
}

function Test-InScrollContainer {
    param([Parameter(Mandatory)][System.Xml.XmlElement]$Node)

    $parent = $Node.ParentNode
    while ($parent -is [System.Xml.XmlElement]) {
        if ($parent.GetAttribute('class') -eq 'android.widget.ScrollView' -or
            $parent.GetAttribute('scrollable') -eq 'true') {
            return $true
        }
        $parent = $parent.ParentNode
    }
    return $false
}

$repositoryRoot = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
if ([string]::IsNullOrWhiteSpace($EvidenceDirectory)) {
    $localDataRoot = if ($env:HAOCHAT_LOCAL_DATA_ROOT) { $env:HAOCHAT_LOCAL_DATA_ROOT } else { 'F:\HaoChat-LocalData' }
    $EvidenceDirectory = Join-Path (Join-Path $localDataRoot 'test-results\android-ui-audit') (Get-Date -Format 'yyyyMMdd-HHmmss')
}
New-Item -ItemType Directory -Path $EvidenceDirectory -Force | Out-Null

if ($PSCmdlet.ParameterSetName -eq 'Device') {
    if ([string]::IsNullOrWhiteSpace($AndroidSdk)) { $AndroidSdk = Resolve-HaoChatAndroidSdk }
    $adb = Join-Path $AndroidSdk 'platform-tools\adb.exe'
    if ([string]::IsNullOrWhiteSpace($Serial)) {
        $devices = @(& $adb devices | Select-String '^emulator-\d+\s+device$' | ForEach-Object { ($_ -split '\s+')[0] })
        if ($devices.Count -ne 1) { throw 'Specify -Serial unless exactly one emulator is connected.' }
        $Serial = $devices[0]
    }
    if ($Serial -notmatch '^emulator-\d+$') { throw 'Live UI audit is restricted to an Android emulator.' }
    $focusedWindow = @(& $adb -s $Serial shell dumpsys window | Select-String 'mCurrentFocus=') -join ' '
    if ($focusedWindow -notmatch 'com\.haochat\.mobile') { throw 'HaoChat is not the focused application.' }
    $densityOutput = @(& $adb -s $Serial shell wm density)
    $densityLine = $densityOutput | Where-Object { $_ -match 'Override density:\s*(\d+)' } | Select-Object -First 1
    if (-not $densityLine) {
        $densityLine = $densityOutput | Where-Object { $_ -match 'Physical density:\s*(\d+)' } | Select-Object -First 1
    }
    if (-not $densityLine) { throw 'Unable to determine emulator density.' }
    $DensityDpi = [int]([regex]::Match($densityLine, '(\d+)').Groups[1].Value)
    $UiXmlPath = Join-Path $EvidenceDirectory 'ui.xml'
    & $adb -s $Serial shell uiautomator dump /sdcard/haochat-ui-audit.xml | Out-Null
    & $adb -s $Serial pull /sdcard/haochat-ui-audit.xml $UiXmlPath | Out-Null
} else {
    $UiXmlPath = (Resolve-Path -LiteralPath $UiXmlPath).Path
}

[xml]$document = Get-Content -LiteralPath $UiXmlPath -Raw
$nodes = @($document.SelectNodes('//node'))
$issues = [System.Collections.Generic.List[object]]::new()
$observations = [System.Collections.Generic.List[object]]::new()
$nodeRows = [System.Collections.Generic.List[object]]::new()
$rootBounds = Convert-Bounds -Bounds $document.hierarchy.node.GetAttribute('bounds') -Density $DensityDpi

foreach ($node in $nodes) {
    $bounds = Convert-Bounds -Bounds $node.GetAttribute('bounds') -Density $DensityDpi
    $label = Get-NodeLabel -Node $node
    $interactive = $node.GetAttribute('enabled') -eq 'true' -and
        ($node.GetAttribute('clickable') -eq 'true' -or $node.GetAttribute('long-clickable') -eq 'true')
    $isInput = $node.GetAttribute('class') -eq 'android.widget.EditText'
    $clippedByScrollableViewport = (Test-InScrollContainer -Node $node) -and
        ($bounds.Left -le $rootBounds.Left -or $bounds.Top -le $rootBounds.Top -or
            $bounds.Right -ge $rootBounds.Right -or $bounds.Bottom -ge $rootBounds.Bottom)
    $row = [pscustomobject]@{
        Class = $node.GetAttribute('class')
        Label = $label
        Bounds = $node.GetAttribute('bounds')
        WidthDp = $bounds.WidthDp
        HeightDp = $bounds.HeightDp
        Enabled = $node.GetAttribute('enabled')
        Clickable = $node.GetAttribute('clickable')
        LongClickable = $node.GetAttribute('long-clickable')
        Password = $node.GetAttribute('password')
        ClippedByScrollableViewport = $clippedByScrollableViewport
    }
    $nodeRows.Add($row)
    if ($interactive -and ($bounds.WidthDp -lt 48 -or $bounds.HeightDp -lt 48)) {
        if ($clippedByScrollableViewport) {
            $observations.Add([pscustomobject]@{ Code = 'INTERACTIVE_CLIPPED_BY_SCROLL_VIEWPORT'; Label = $label; Class = $row.Class; Bounds = $row.Bounds; Detail = "$($bounds.WidthDp)x$($bounds.HeightDp)dp visible; capture a scrolled state to verify the full target." })
        } else {
            $issues.Add([pscustomobject]@{ Code = 'TOUCH_TARGET_TOO_SMALL'; Label = $label; Class = $row.Class; Bounds = $row.Bounds; Detail = "$($bounds.WidthDp)x$($bounds.HeightDp)dp" })
        }
    }
    if ($isInput -and [string]::IsNullOrWhiteSpace($label)) {
        if ($clippedByScrollableViewport) {
            $observations.Add([pscustomobject]@{ Code = 'INPUT_LABEL_CLIPPED_BY_SCROLL_VIEWPORT'; Label = ''; Class = $row.Class; Bounds = $row.Bounds; Detail = 'Input semantics are clipped; capture a scrolled state to verify its label.' })
        } else {
            $issues.Add([pscustomobject]@{ Code = 'INPUT_LABEL_MISSING'; Label = ''; Class = $row.Class; Bounds = $row.Bounds; Detail = 'EditText has no text or content description in its semantics subtree.' })
        }
    }
    if ($isInput -and $label -match '密码' -and $node.GetAttribute('password') -ne 'true') {
        $issues.Add([pscustomobject]@{ Code = 'PASSWORD_FLAG_MISSING'; Label = $label; Class = $row.Class; Bounds = $row.Bounds; Detail = 'Password-labelled input is not marked password=true.' })
    }
    if ($node.GetAttribute('password') -eq 'true' -and -not [string]::IsNullOrWhiteSpace($node.GetAttribute('text'))) {
        $issues.Add([pscustomobject]@{ Code = 'PASSWORD_TEXT_EXPOSED'; Label = $label; Class = $row.Class; Bounds = $row.Bounds; Detail = 'Password node exposes non-empty text in UIAutomator.' })
    }
}

$documentText = $document.OuterXml
foreach ($required in $RequiredText) {
    if (-not $documentText.Contains($required)) {
        $issues.Add([pscustomobject]@{ Code = 'REQUIRED_TEXT_MISSING'; Label = $required; Class = ''; Bounds = ''; Detail = 'Required text was not found in the UI hierarchy.' })
    }
}

$nodeRows | Export-Csv -LiteralPath (Join-Path $EvidenceDirectory 'nodes.csv') -NoTypeInformation -Encoding utf8
@($issues) | Export-Csv -LiteralPath (Join-Path $EvidenceDirectory 'issues.csv') -NoTypeInformation -Encoding utf8
@($observations) | Export-Csv -LiteralPath (Join-Path $EvidenceDirectory 'observations.csv') -NoTypeInformation -Encoding utf8
$result = if ($issues.Count -eq 0) { 'PASS_UI_AUDIT' } else { 'FAIL_UI_AUDIT' }
$interactiveCount = @($nodeRows | Where-Object { $_.Enabled -eq 'true' -and ($_.Clickable -eq 'true' -or $_.LongClickable -eq 'true') }).Count
$summary = [ordered]@{
    capturedAt = (Get-Date).ToString('o')
    result = $result
    source = $UiXmlPath
    serial = if ($PSCmdlet.ParameterSetName -eq 'Device') { $Serial } else { $null }
    densityDpi = $DensityDpi
    nodeCount = $nodeRows.Count
    interactiveNodeCount = $interactiveCount
    issueCount = $issues.Count
    observationCount = $observations.Count
    clippedInteractiveCount = @($observations | Where-Object Code -eq 'INTERACTIVE_CLIPPED_BY_SCROLL_VIEWPORT').Count
    requiredText = $RequiredText
}
$summary | ConvertTo-Json -Depth 4 | Out-File -LiteralPath (Join-Path $EvidenceDirectory 'summary.json') -Encoding utf8
$summary | ConvertTo-Json -Depth 4
Write-Host "Evidence: $EvidenceDirectory"
if ($issues.Count -gt 0) { exit 1 }
