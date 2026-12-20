[CmdletBinding()]
param([Parameter(Mandatory)] [string]$Manifest)
$ErrorActionPreference = 'Stop'
$manifestPath = (Resolve-Path -LiteralPath $Manifest).Path
$root = Split-Path -Parent $manifestPath
$data = Get-Content -LiteralPath $manifestPath -Raw | ConvertFrom-Json
if ($data.schemaVersion -ne 'haochat.offline-images.v1') { throw 'Unsupported offline manifest.' }
foreach ($image in $data.images) {
    $archive = Join-Path $root $image.archive
    $actual = (Get-FileHash -Algorithm SHA256 -LiteralPath $archive).Hash.ToLowerInvariant()
    if ($actual -ne $image.sha256) { throw "Checksum mismatch: $($image.archive)" }
    & docker load --input $archive | Out-Null
    if ($LASTEXITCODE -ne 0) { throw "Image import failed: $($image.name)" }
}
[ordered]@{schemaVersion='haochat.offline-import.v1';status='IMPORTED';count=$data.images.Count} |
    ConvertTo-Json -Compress
