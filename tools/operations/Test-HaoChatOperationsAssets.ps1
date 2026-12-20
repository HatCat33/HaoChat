[CmdletBinding()]
param([string]$EvidenceDirectory)
$ErrorActionPreference = 'Stop'
$root = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
$rootPrefix = $root.TrimEnd('\') + '\'
if ([string]::IsNullOrWhiteSpace($EvidenceDirectory)) { throw 'EvidenceDirectory is required.' }
$evidence = [IO.Path]::GetFullPath($EvidenceDirectory)
if ($evidence.StartsWith($rootPrefix, [StringComparison]::OrdinalIgnoreCase)) { throw 'Evidence must be outside the repository.' }
[IO.Directory]::CreateDirectory($evidence) | Out-Null
$scripts = Get-ChildItem -LiteralPath $PSScriptRoot -Filter '*.ps1'
foreach ($script in $scripts) {
    [void][scriptblock]::Create((Get-Content -LiteralPath $script.FullName -Raw))
}
$backupScript = Get-Content -LiteralPath (Join-Path $PSScriptRoot 'Backup-HaoChatPrivate.ps1') -Raw
if ($backupScript -notmatch "EncryptionCommand is intentionally not executed" -or
    $backupScript -notmatch "Production backup is blocked" -or
    $backupScript -match "encryption=if") {
    throw 'Backup script must fail closed for production encryption and label rehearsal output explicitly.'
}
# Check only versioned configuration examples, never the operator's environment or private files.
function Read-SetupAsset([string]$RelativePath) {
    return [IO.File]::ReadAllText((Join-Path $root $RelativePath))
}
$guide = Read-SetupAsset 'docs/EXTERNAL_SERVICE_SETUP.md'
$binding = Read-SetupAsset 'src/main/resources/application.yml'
$appExample = Read-SetupAsset '.env.example'
$deployExample = Read-SetupAsset 'deploy/private/private.env.example'
$compose = Read-SetupAsset 'deploy/private/compose.private.yaml'
$doctor = Read-SetupAsset 'src/main/java/com/haochat/system/operations/infrastructure/ConfigurationDoctor.java'
$audit = Read-SetupAsset 'tools/quality/Invoke-DependencyAudit.ps1'
$entry = Read-SetupAsset 'deploy/private/app-entrypoint.sh'
$documented = @([regex]::Matches($guide, '\bHAOCHAT_[A-Z0-9_]+\b') | ForEach-Object { $_.Value } | Sort-Object -Unique)
foreach ($required in @('HAOCHAT_DEVICE_CODE_WEBHOOK_URL', 'HAOCHAT_PHONE_CODE_WEBHOOK_URL',
        'HAOCHAT_EMAIL_CODE_WEBHOOK_URL', 'HAOCHAT_DOCUMENT_OFFICE_ADAPTER', 'HAOCHAT_RTC_TURN_URLS',
        'HAOCHAT_RTC_PREFLIGHT_HOST', 'HAOCHAT_RTC_PREFLIGHT_PORT', 'HAOCHAT_SECRETS_DIR', 'HAOCHAT_NVD_API_KEY')) {
    if ($documented -cnotcontains $required) { throw "Setup guide missing variable $required" }
}
foreach ($key in $documented) {
    $assignment = '(?m)^' + [regex]::Escape($key) + '='
    if ($key -ceq 'HAOCHAT_NVD_API_KEY') {
        if (-not $audit.Contains($key) -or $compose.Contains($key)) { throw 'Audit key must stay in audit tooling.' }
    } elseif ($key -cin @('HAOCHAT_RTC_PREFLIGHT_HOST','HAOCHAT_RTC_PREFLIGHT_PORT','HAOCHAT_SECRETS_DIR')) {
        if ($deployExample -cnotmatch $assignment -or -not $compose.Contains($key) -or
            ($key -cne 'HAOCHAT_SECRETS_DIR' -and -not $doctor.Contains($key))) {
            throw "Private deployment binding missing for $key"
        }
    } elseif ($appExample -cnotmatch $assignment -or -not $binding.Contains('${' + $key + ':')) {
        throw "Application binding or example missing for $key"
    }
}
foreach ($channel in @('device','login')) {
    $variable = if ($channel -eq 'device') { 'HAOCHAT_DEVICE_CODE_WEBHOOK_TOKEN' } else { 'HAOCHAT_VERIFICATION_WEBHOOK_TOKEN' }
    $name = $variable.Substring(8).ToLowerInvariant()
    $file = "compose.$channel-code.yaml"
    $overlay = Read-SetupAsset "deploy/private/$file"
    if (-not $guide.Contains($file) -or -not $guide.Contains($name) -or
        -not $overlay.Contains("${variable}_FILE: /run/secrets/$name") -or
        -not $entry.Contains("load_secret $variable") -or $appExample -cnotmatch ('(?m)^' + $variable + '=\r?$')) {
        throw "Secret mount or example mismatch for $variable"
    }
}
$migrations = Get-ChildItem -LiteralPath (Join-Path $root 'src\main\resources\db\migration') -Filter 'V*.sql' |
    ForEach-Object { if ($_.Name -match '^V(\d+)__') { [int]$matches[1] } } | Sort-Object
if ($migrations.Count -ne 44 -or $migrations[0] -ne 1 -or $migrations[-1] -ne 44) { throw 'Migration range must remain continuous V1-V44.' }
for ($index=0; $index -lt $migrations.Count; $index++) { if ($migrations[$index] -ne $index+1) { throw 'Migration gap detected.' } }
. (Join-Path $PSScriptRoot 'RestoreSchema.ps1')
$currentVersion = [string]$migrations[-1]
$currentSummary = "$currentVersion|0|$currentVersion|$currentVersion|1"
if (-not (Test-HaoChatRestoredSchema $currentVersion $currentSummary)) { throw 'Current restore version rejected.' }
if (Test-HaoChatRestoredSchema '42' $currentSummary) { throw 'Restore manifest mismatch accepted.' }
foreach ($invalid in @('42|0|42|42|1','45|0|45|45|1','44|1|44|44|1','44|0|43|43|1','44|0|44|43|1','44|0|44|44|0','')) {
    if (Test-HaoChatRestoredSchema $currentVersion $invalid) { throw 'Invalid restore history accepted.' }
}
$python = Get-Command python -ErrorAction Stop
& $python.Source -c "import json,yaml,pathlib; r=pathlib.Path(r'$root'); [yaml.safe_load(p.read_text(encoding='utf-8')) for p in (r/'deploy/private').glob('compose.*.yaml')]; yaml.safe_load((r/'deploy/private/observability/prometheus.yml').read_text(encoding='utf-8')); a=yaml.safe_load((r/'deploy/private/observability/haochat-alerts.yml').read_text(encoding='utf-8')); assert len(a['groups'])==3; json.loads((r/'deploy/private/observability/dashboard.json').read_text(encoding='utf-8')); json.loads((r/'deploy/private/offline-images.json').read_text(encoding='utf-8'))"
if ($LASTEXITCODE -ne 0) { throw 'YAML or JSON parsing failed.' }
$result = [ordered]@{schemaVersion='haochat.operations-assets.v1';status='PASS';powershellScripts=$scripts.Count;
    migrations='V1-V44';yamlJson='PARSED';setupVariables=$documented.Count}
$result | ConvertTo-Json | Tee-Object -FilePath (Join-Path $evidence 'operations-assets.json')
