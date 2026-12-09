function Resolve-HaoChatAndroidSdk {
    [CmdletBinding()]
    param(
        [switch]$RequireEmulator,
        [switch]$RequireSystemImages
    )

    $candidates = @(
        $env:ANDROID_HOME,
        $env:ANDROID_SDK_ROOT,
        'E:\download\Programming\Android\androidsdk',
        'E:\download\Programming\Android_Sdk'
    ) | Where-Object { -not [string]::IsNullOrWhiteSpace($_) } | Select-Object -Unique

    foreach ($candidate in $candidates) {
        if (-not (Test-Path -LiteralPath (Join-Path $candidate 'platform-tools\adb.exe') -PathType Leaf)) {
            continue
        }
        if ($RequireEmulator -and
            -not (Test-Path -LiteralPath (Join-Path $candidate 'emulator\emulator.exe') -PathType Leaf)) {
            continue
        }
        if ($RequireSystemImages -and
            -not (Test-Path -LiteralPath (Join-Path $candidate 'system-images') -PathType Container)) {
            continue
        }
        return (Resolve-Path -LiteralPath $candidate).Path
    }

    throw 'No Android SDK matched the required adb/emulator/system-image capabilities. Set ANDROID_HOME or pass -AndroidSdk explicitly.'
}
