[CmdletBinding()]
param(
    [Parameter(Mandatory)] [string]$Destination,
    [Parameter(Mandatory)] [string]$ApplicationImage
)

$ErrorActionPreference = 'Stop'
$projectRoot = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
$projectPrefix = $projectRoot.TrimEnd('\') + '\'
$destinationPath = [IO.Path]::GetFullPath($Destination)
$userProfileRoot = if ([string]::IsNullOrWhiteSpace($env:USERPROFILE)) { $null } else {
    [IO.Path]::GetFullPath($env:USERPROFILE).TrimEnd('\')
}
if ($destinationPath.StartsWith($projectPrefix, [StringComparison]::OrdinalIgnoreCase) -or
    [IO.Path]::GetPathRoot($destinationPath) -eq $destinationPath -or
    ($null -ne $userProfileRoot -and $destinationPath.TrimEnd('\').Equals($userProfileRoot,
        [StringComparison]::OrdinalIgnoreCase))) {
    throw 'Offline image archive destination must be narrow and outside the repository.'
}
if ($ApplicationImage -notmatch '(^sha256:[a-fA-F0-9]{64}$|^.+@sha256:[a-fA-F0-9]{64}$)') {
    throw 'ApplicationImage must use an immutable local image ID or registry manifest digest.'
}
[IO.Directory]::CreateDirectory($destinationPath) | Out-Null
$images = @(
    [ordered]@{name='application';source=$ApplicationImage;reference=$ApplicationImage;archive='haochat-application.tar'},
    [ordered]@{name='postgresql';source='https://hub.docker.com/_/postgres';reference='postgres@sha256:bb377b7239d2774ac8cc76f481596ce96c5a6b5e9d141f6d0a0ee371a6e7c0f2';archive='postgres-17.7-alpine.tar'},
    [ordered]@{name='redis';source='https://hub.docker.com/_/redis';reference='redis@sha256:4eec4565e45aa0b3966554c866bc73211e281b0b3d89fe9a33c982e6faca809d';archive='redis-8.4.0-alpine.tar'},
    [ordered]@{name='prometheus';source='https://hub.docker.com/r/prom/prometheus';reference='prom/prometheus@sha256:49214755b6153f90a597adcbff0252cc61069f8ab69ce8411285cd4a560e8038';archive='prometheus-3.7.3.tar'}
)
foreach ($image in $images) {
    & docker image inspect $image.reference | Out-Null
    if ($LASTEXITCODE -ne 0) { throw "Image unavailable: $($image.name)" }
    $archive = Join-Path $destinationPath $image.archive
    & docker save --output $archive $image.reference
    if ($LASTEXITCODE -ne 0) { throw "Image export failed: $($image.name)" }
    $image.sha256 = (Get-FileHash -Algorithm SHA256 -LiteralPath $archive).Hash.ToLowerInvariant()
    $image.bytes = (Get-Item -LiteralPath $archive).Length
}
$manifest = [ordered]@{schemaVersion='haochat.offline-images.v1';createdAt=(Get-Date).ToUniversalTime().ToString('o');
    platform='linux/amd64';images=$images}
$manifestPath = Join-Path $destinationPath 'offline-images.manifest.json'
$manifest | ConvertTo-Json -Depth 5 | Set-Content -LiteralPath $manifestPath -Encoding UTF8
(Get-FileHash -Algorithm SHA256 -LiteralPath $manifestPath).Hash.ToLowerInvariant() |
    Set-Content -LiteralPath (Join-Path $destinationPath 'offline-images.manifest.sha256') -Encoding ascii
Write-Output $manifestPath
