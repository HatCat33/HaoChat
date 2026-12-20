[CmdletBinding()]
param(
    [Parameter(Mandatory)] [string]$ComposeProject,
    [Parameter(Mandatory)] [string]$BackupDirectory,
    [Parameter(Mandatory)] [string]$RestoredFilesDirectory
)
$ErrorActionPreference = 'Stop'
$projectRoot = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
$projectPrefix = $projectRoot.TrimEnd('\') + '\'
$userProfileRoot = if ([string]::IsNullOrWhiteSpace($env:USERPROFILE)) { $null } else {
    [IO.Path]::GetFullPath($env:USERPROFILE).TrimEnd('\')
}
if ($ComposeProject -notmatch '^haochat-ep18-drill-[a-z0-9-]+$') { throw 'Restore is limited to explicitly named EP-18 drill projects.' }
$backup = (Resolve-Path -LiteralPath $BackupDirectory).Path
$restoreFiles = [IO.Path]::GetFullPath($RestoredFilesDirectory)
if ($backup.StartsWith($projectPrefix, [StringComparison]::OrdinalIgnoreCase) -or
    $restoreFiles.StartsWith($projectPrefix, [StringComparison]::OrdinalIgnoreCase) -or
    [IO.Path]::GetPathRoot($restoreFiles) -eq $restoreFiles -or
    ($null -ne $userProfileRoot -and $restoreFiles.TrimEnd('\').Equals($userProfileRoot,
        [StringComparison]::OrdinalIgnoreCase))) { throw 'Restore paths must be narrow and outside the repository.' }
if (Test-Path -LiteralPath $restoreFiles) {
    if ((Get-ChildItem -LiteralPath $restoreFiles -Force | Measure-Object).Count -ne 0) { throw 'RestoredFilesDirectory must be empty.' }
} else { [IO.Directory]::CreateDirectory($restoreFiles) | Out-Null }
$manifest = Get-Content -LiteralPath (Join-Path $backup 'manifest.json') -Raw | ConvertFrom-Json
if ($manifest.schemaVersion -ne 'haochat.backup.v1') { throw 'Unsupported backup manifest.' }
foreach ($pair in @(@('databaseArchive','databaseSha256'),@('filesArchive','filesSha256'))) {
    $archive = Join-Path $backup $manifest.($pair[0])
    $actual = (Get-FileHash $archive -Algorithm SHA256).Hash.ToLowerInvariant()
    if ($actual -ne $manifest.($pair[1])) { throw "Backup checksum mismatch: $($pair[0])" }
}
$postgres = (& docker ps --filter "label=com.docker.compose.project=$ComposeProject" --filter 'label=com.docker.compose.service=postgres' --format '{{.ID}}').Trim()
if ($postgres -notmatch '^[a-f0-9]{12,64}$') { throw 'Exactly one running drill PostgreSQL container is required.' }
$userTables = [int]((& docker exec $postgres psql -U haochat -d haochat -Atc "SELECT count(*) FROM pg_tables WHERE schemaname='public'").Trim())
if ($userTables -ne 0) { throw 'Restore target database is not fresh.' }
$tempDump = '/var/lib/postgresql/data/.haochat-restore-drill.dump'
try {
    & docker cp (Join-Path $backup $manifest.databaseArchive) "$postgres`:$tempDump"
    if ($LASTEXITCODE -ne 0) { throw 'Copy to restore target failed.' }
    & docker exec -u postgres $postgres pg_restore -U haochat -d haochat --exit-on-error --no-owner $tempDump
    if ($LASTEXITCODE -ne 0) { throw 'pg_restore failed.' }
    & tar -xzf (Join-Path $backup $manifest.filesArchive) -C $restoreFiles
    if ($LASTEXITCODE -ne 0) { throw 'File restore failed.' }
    . (Join-Path $PSScriptRoot 'RestoreSchema.ps1')
    $query = @'
SELECT max(version::integer), count(*) FILTER (WHERE success IS NOT TRUE OR version IS NULL OR version !~ '^[1-9][0-9]*$'),
       count(*), count(DISTINCT version), min(version::integer) FROM flyway_schema_history
'@
    $summary = & docker exec $postgres psql -X -v ON_ERROR_STOP=1 -U haochat -d haochat -Atc $query
    if ($LASTEXITCODE -ne 0 -or $summary -notmatch '^[0-9]+\|[0-9]+\|[0-9]+\|[0-9]+\|[0-9]+$') {
        throw 'Could not verify restored migration history.'
    }
    $fields = $summary.Split('|')
    $verified = Test-HaoChatRestoredSchema -ManifestVersion $manifest.flywayVersion -Summary $summary
    [ordered]@{schemaVersion='haochat.restore-drill.v1';status=if($verified){'RESTORED'}else{'INVALID'};
        flywayVersion=$fields[0];failedMigrations=[int]$fields[1];filesPath=$restoreFiles} | ConvertTo-Json -Compress
    if (-not $verified) { throw 'Restored schema does not match the manifest and this application.' }
} finally {
    & docker exec -u postgres $postgres rm -f $tempDump 2>$null | Out-Null
}
