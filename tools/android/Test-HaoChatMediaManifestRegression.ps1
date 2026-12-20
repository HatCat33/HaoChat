[CmdletBinding()]
param([Parameter(Mandatory)][string]$EvidenceDirectory)

$ErrorActionPreference = 'Stop'
$root = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
$merged = Join-Path $root 'clients\android\app\build\intermediates\merged_manifests'
$manifestPath = Join-Path $merged 'release\processReleaseManifest\AndroidManifest.xml'
$gate = Join-Path $PSScriptRoot 'Test-HaoChatAndroidManifestSecurity.ps1'
$namespace = 'http://schemas.android.com/apk/res/android'
$null = New-Item -ItemType Directory -Force -Path $EvidenceDirectory

function Assert-ManifestCase([string]$Name, [string]$Expected, [scriptblock]$Change) {
    [xml]$doc = Get-Content -LiteralPath $manifestPath -Raw
    $manifest = $doc.DocumentElement
    $legacy = $manifest.'uses-permission' | Where-Object { $_.name -eq 'android.permission.BLUETOOTH' }
    $camera = $manifest.'uses-feature' | Where-Object { $_.name -eq 'android.hardware.camera' }
    $null = & $Change
    $folder = Join-Path $EvidenceDirectory $Name
    $null = New-Item -ItemType Directory -Force -Path $folder
    $fixture = Join-Path $folder 'fixture.xml'
    $doc.Save($fixture)
    & pwsh -NoProfile -NonInteractive -File $gate -ReleaseManifestPath $fixture -EvidenceDirectory $folder | Out-Null
    $resultCode = $LASTEXITCODE
    $rows = @(Import-Csv -LiteralPath (Join-Path $folder 'violations.csv'))
    if ($Expected) {
        if ($resultCode -ne 1 -or !($rows | Where-Object { $_.Variant -eq 'Release' -and $_.Code -eq $Expected })) {
            throw "$Name did not reject the altered manifest for $Expected"
        }
    } elseif ($resultCode -ne 0 -or $rows.Count -ne 0) { throw 'Unmodified manifest did not pass.' }
    Write-Output "PASS $Name"
}

Assert-ManifestCase 'baseline' '' {}
Assert-ManifestCase 'bluetooth-uncapped' 'BLUETOOTH_SCOPE_INVALID' { $legacy.RemoveAttribute('maxSdkVersion', $namespace) }
Assert-ManifestCase 'bluetooth-31' 'BLUETOOTH_SCOPE_INVALID' { $legacy.SetAttribute('maxSdkVersion', $namespace, '31') }
Assert-ManifestCase 'camera-required' 'CAMERA_NOT_OPTIONAL' { $camera.SetAttribute('required', $namespace, 'true') }
Assert-ManifestCase 'duplicate' 'REQUIRED_PERMISSION_COUNT_INVALID' { $manifest.AppendChild($legacy.CloneNode($true)) }
Assert-ManifestCase 'missing' 'REQUIRED_PERMISSION_COUNT_INVALID' { $manifest.RemoveChild($legacy) }
Assert-ManifestCase 'unapproved' 'UNAPPROVED_PERMISSION' {
    $newNode = $doc.CreateElement('uses-permission')
    $newNode.SetAttribute('name', $namespace, 'android.permission.READ_CONTACTS')
    $manifest.AppendChild($newNode)
}
Assert-ManifestCase 'sdk-specific' 'UNAPPROVED_PERMISSION_VARIANT' {
    $newNode = $doc.CreateElement('uses-permission-sdk-23')
    $newNode.SetAttribute('name', $namespace, 'android.permission.BLUETOOTH_SCAN')
    $manifest.AppendChild($newNode)
}
exit 0
