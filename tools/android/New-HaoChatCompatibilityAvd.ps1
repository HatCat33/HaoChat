[CmdletBinding()]
param(
    [ValidateRange(26, 35)]
    [int]$ApiLevel,
    [string]$AndroidSdk
)

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'Resolve-HaoChatAndroidSdk.ps1')
if ([string]::IsNullOrWhiteSpace($AndroidSdk)) {
    $AndroidSdk = Resolve-HaoChatAndroidSdk -RequireEmulator -RequireSystemImages
}
$avdHome = Join-Path $env:USERPROFILE '.android\avd'
$imageRoot = Join-Path $AndroidSdk "system-images\android-$ApiLevel"
$requiredFiles = @('build.prop', 'kernel-ranchu', 'ramdisk.img', 'system.img', 'userdata.img', 'vendor.img')

if (-not (Test-Path -LiteralPath $imageRoot -PathType Container)) {
    throw "No system image directory is installed for API $ApiLevel"
}

$image = Get-ChildItem -LiteralPath $imageRoot -Directory -Recurse |
    Where-Object {
        $candidate = $_.FullName
        ($requiredFiles | Where-Object { -not (Test-Path -LiteralPath (Join-Path $candidate $_) -PathType Leaf) }).Count -eq 0
    } |
    Sort-Object FullName |
    Select-Object -First 1
if (-not $image) {
    throw "API $ApiLevel has no complete system image. Finish the SDK download before creating an AVD."
}

$relativeImage = $image.FullName.Substring($AndroidSdk.TrimEnd('\').Length + 1).Replace('/', '\') + '\'
$buildProperties = Get-Content -LiteralPath (Join-Path $image.FullName 'build.prop')
$abi = (($buildProperties | Select-String '^ro.product.cpu.abi=' | Select-Object -First 1).Line -split '=', 2)[1]
$tagDirectory = $image.Parent.Name
$tagId = if ($tagDirectory -eq 'google_atd') { 'google_atd' } elseif ($tagDirectory -eq 'google_apis_playstore') {
    'google_apis_playstore'
} else { $tagDirectory }
$tagDisplay = switch ($tagId) {
    'google_atd' { 'Google APIs ATD' }
    'google_apis_playstore' { 'Google Play' }
    'google_apis' { 'Google APIs' }
    default { $tagId }
}
$name = "HaoChat_API_$ApiLevel"
$directory = Join-Path $avdHome "$name.avd"
$iniPath = Join-Path $avdHome "$name.ini"
if ((Test-Path -LiteralPath $directory) -or (Test-Path -LiteralPath $iniPath)) {
    throw "AVD $name already exists. Remove it explicitly in Android Studio before recreating it."
}

New-Item -ItemType Directory -Path $directory -Force | Out-Null
$skinPath = Join-Path $AndroidSdk 'skins\pixel_3'
$config = @"
AvdId=$name
PlayStore.enabled=false
abi.type=$abi
avd.ini.displayname=HaoChat API $ApiLevel
avd.ini.encoding=UTF-8
disk.dataPartition.size=4294967296
fastboot.forceColdBoot=yes
fastboot.forceFastBoot=no
hw.accelerometer=yes
hw.audioInput=no
hw.battery=yes
hw.camera.back=none
hw.camera.front=none
hw.cpu.arch=$abi
hw.cpu.ncore=4
hw.device.manufacturer=Google
hw.device.name=pixel_3
hw.gps=yes
hw.gpu.enabled=yes
hw.gpu.mode=auto
hw.initialOrientation=portrait
hw.keyboard=yes
hw.lcd.density=440
hw.lcd.height=2160
hw.lcd.width=1080
hw.mainKeys=no
hw.ramSize=2048
hw.sdCard=yes
image.sysdir.1=$relativeImage
runtime.network.latency=none
runtime.network.speed=full
showDeviceFrame=no
skin.dynamic=yes
skin.name=pixel_3
skin.path=$skinPath
tag.display=$tagDisplay
tag.id=$tagId
target=android-$ApiLevel
vm.heapSize=256
"@
$ini = @"
avd.ini.encoding=UTF-8
path=$directory
path.rel=avd\$name.avd
target=android-$ApiLevel
"@

[System.IO.File]::WriteAllText((Join-Path $directory 'config.ini'), $config, [System.Text.UTF8Encoding]::new($false))
[System.IO.File]::WriteAllText($iniPath, $ini, [System.Text.UTF8Encoding]::new($false))
Write-Host "Created AVD $name from $relativeImage"
