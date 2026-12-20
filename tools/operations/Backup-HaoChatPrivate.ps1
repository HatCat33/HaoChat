[CmdletBinding()]
param(
    [Parameter(Mandatory)] [string]$ComposeProject,
    [Parameter(Mandatory)] [string]$Destination,
    [switch]$AllowUnencryptedRehearsal,
    [string]$EncryptionCommand
)

$ErrorActionPreference = 'Stop'
$projectRoot = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
$projectPrefix = $projectRoot.TrimEnd('\') + '\'
$destinationRoot = [IO.Path]::GetFullPath($Destination)
$userProfileRoot = if ([string]::IsNullOrWhiteSpace($env:USERPROFILE)) { $null } else {
    [IO.Path]::GetFullPath($env:USERPROFILE).TrimEnd('\')
}
if ($ComposeProject -notmatch '^haochat-(private|ep18-drill)-[a-z0-9-]+$') { throw 'Compose project name is outside the allowed HaoChat scope.' }
if ($destinationRoot.StartsWith($projectPrefix, [StringComparison]::OrdinalIgnoreCase) -or
    [IO.Path]::GetPathRoot($destinationRoot) -eq $destinationRoot -or
    ($null -ne $userProfileRoot -and $destinationRoot.TrimEnd('\').Equals($userProfileRoot,
        [StringComparison]::OrdinalIgnoreCase))) { throw 'Backup destination is unsafe, broad, or inside the repository.' }
if (-not [string]::IsNullOrWhiteSpace($EncryptionCommand)) {
    throw 'EncryptionCommand is intentionally not executed. Integrate an approved KMS/HSM encryption adapter before production use.'
}
if (-not $AllowUnencryptedRehearsal) {
    throw 'Production backup is blocked until an approved KMS/HSM encryption adapter is implemented and independently verified.'
}
$containers = @{}
foreach ($service in @('postgres','app')) {
    $id = (& docker ps --filter "label=com.docker.compose.project=$ComposeProject" --filter "label=com.docker.compose.service=$service" --format '{{.ID}}').Trim()
    if ($LASTEXITCODE -ne 0 -or $id -notmatch '^[a-f0-9]{12,64}$') { throw "Exactly one running $service container is required." }
    $containers[$service] = $id
}
$stamp = (Get-Date).ToUniversalTime().ToString('yyyyMMddTHHmmssZ')
$backupId = "$ComposeProject-$stamp"
$backup = Join-Path $destinationRoot $backupId
[IO.Directory]::CreateDirectory($backup) | Out-Null
$dbArchive = Join-Path $backup 'postgres.dump'
$fileArchive = Join-Path $backup 'files.tar.gz'
$tempDump = "/var/lib/postgresql/data/.haochat-backup-$stamp.dump"
$paused = $false
try {
    & docker pause $containers.app | Out-Null
    if ($LASTEXITCODE -ne 0) { throw 'Failed to quiesce the application container.' }
    $paused = $true
    & docker exec -u postgres $containers.postgres pg_dump -Fc -U haochat -d haochat -f $tempDump
    if ($LASTEXITCODE -ne 0) { throw 'pg_dump failed.' }
    & docker cp "$($containers.postgres):$tempDump" $dbArchive
    if ($LASTEXITCODE -ne 0) { throw 'Copying the database archive failed.' }
    $appImage = (& docker inspect --format '{{.Config.Image}}' $containers.app).Trim()
    & docker run --rm --volumes-from $containers.app -v "${backup}:/backup" --entrypoint sh $appImage `
        -c 'tar -C /var/lib/haochat/files -czf /backup/files.tar.gz .'
    if ($LASTEXITCODE -ne 0) { throw 'File backend archive failed.' }
    & docker unpause $containers.app | Out-Null
    if ($LASTEXITCODE -ne 0) { throw 'Failed to resume the application container.' }
    $paused = $false
    $flyway = (& docker exec $containers.postgres psql -U haochat -d haochat -Atc "SELECT max(CAST(version AS INTEGER)) FROM flyway_schema_history WHERE success").Trim()
    $manifest = [ordered]@{schemaVersion='haochat.backup.v1';toolVersion='HC-PRIVATE-DEPLOY-001/1.0';
        backupId=$backupId;correlationId=$backupId;createdAt=(Get-Date).ToUniversalTime().ToString('o');
        consistency='CONTROLLED_REHEARSAL_QUIESCED';flywayVersion=$flyway;
        databaseArchive='postgres.dump';databaseSha256=(Get-FileHash $dbArchive -Algorithm SHA256).Hash.ToLowerInvariant();
        filesArchive='files.tar.gz';filesSha256=(Get-FileHash $fileArchive -Algorithm SHA256).Hash.ToLowerInvariant();
        encryption='UNENCRYPTED_REHEARSAL';
        redisBoundary='EXCLUDED_REBUILDABLE';retention='7 daily, 4 weekly, 12 monthly; legal hold forbids deletion'}
    $manifestPath = Join-Path $backup 'manifest.json'
    $manifest | ConvertTo-Json -Depth 4 | Set-Content -LiteralPath $manifestPath -Encoding UTF8
    (Get-FileHash $manifestPath -Algorithm SHA256).Hash.ToLowerInvariant() | Set-Content -LiteralPath (Join-Path $backup 'manifest.sha256') -Encoding ascii
    [DateTimeOffset]::UtcNow.ToUnixTimeSeconds() | & docker exec -i $containers.app sh -c 'cat > /var/lib/haochat/operations/last-backup-epoch'
    if ($LASTEXITCODE -ne 0) { throw 'Backup freshness marker update failed.' }
    Write-Output $backup
} finally {
    if ($paused) { & docker unpause $containers.app 2>$null | Out-Null }
    & docker exec -u postgres $containers.postgres rm -f $tempDump 2>$null | Out-Null
}
