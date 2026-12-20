[CmdletBinding()]
param(
    [Parameter(Mandatory)] [string]$Destination,
    [Parameter(Mandatory)] [string]$ApplicationImage,
    [Parameter(Mandatory)] [string]$ProjectName,
    [int]$BindPort = 18180,
    [int]$PrometheusPort = 19190,
    [switch]$AllowPendingMigrations,
    [switch]$PreserveExistingSecrets
)
$ErrorActionPreference = 'Stop'
$root = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
$rootPrefix = $root.TrimEnd('\') + '\'
$destinationPath = [IO.Path]::GetFullPath($Destination)
if ($destinationPath.StartsWith($rootPrefix, [StringComparison]::OrdinalIgnoreCase)) { throw 'Drill configuration must be outside the repository.' }
if ($ProjectName -notmatch '^haochat-ep18-drill-[a-z0-9-]+$') { throw 'ProjectName must use the dedicated EP-18 drill prefix.' }
if ($ApplicationImage -notmatch '^sha256:[a-fA-F0-9]{64}$') { throw 'Drill ApplicationImage must be an immutable local image ID.' }
[IO.Directory]::CreateDirectory($destinationPath) | Out-Null
$secrets = Join-Path $destinationPath 'secrets'
[IO.Directory]::CreateDirectory($secrets) | Out-Null
function New-Secret([int]$bytes) {
    $buffer = [byte[]]::new($bytes)
    $generator = [Security.Cryptography.RandomNumberGenerator]::Create()
    try { $generator.GetBytes($buffer) } finally { $generator.Dispose() }
    return ([BitConverter]::ToString($buffer) -replace '-', '').ToLowerInvariant()
}
foreach ($item in @(@('db_password',24),@('redis_password',24),@('metrics_token',32),
        @('open_platform_signing_master_key',32),@('bootstrap_token',32),
        @('rtc_turn_shared_secret',32),@('office_callback_secret',32))) {
    $secretPath = Join-Path $secrets $item[0]
    if (-not ($PreserveExistingSecrets -and (Test-Path -LiteralPath $secretPath))) {
        [IO.File]::WriteAllText($secretPath, (New-Secret $item[1]), [Text.UTF8Encoding]::new($false))
    }
}
$environment = Join-Path $destinationPath 'private.env'
$lines = @(
    "HAOCHAT_COMPOSE_PROJECT_NAME=$ProjectName",
    "HAOCHAT_APP_IMAGE=$ApplicationImage",
    "HAOCHAT_SECRETS_DIR=$($secrets -replace '\\','/')",
    'HAOCHAT_PUBLIC_BASE_URL=https://localhost.invalid',
    'HAOCHAT_TRUSTED_PROXY_HOPS=1',
    "HAOCHAT_INSTANCE_ID=$ProjectName-app01",
    "HAOCHAT_BIND_PORT=$BindPort",
    "HAOCHAT_PROMETHEUS_PORT=$PrometheusPort",
    'HAOCHAT_DB_NAME=haochat',
    'HAOCHAT_DB_USERNAME=haochat',
    'HAOCHAT_MIN_FREE_BYTES=1048576',
    "HAOCHAT_DOCTOR_ALLOW_PENDING_MIGRATIONS=$($AllowPendingMigrations.ToString().ToLowerInvariant())",
    'HAOCHAT_BOOTSTRAP_ENABLED=false',
    'HAOCHAT_OPEN_PLATFORM_WEBHOOKS_ENABLED=false',
    'HAOCHAT_RTC_ENABLED=false',
    'HAOCHAT_RTC_ADAPTER=disabled',
    'HAOCHAT_RTC_MEETING_ADAPTER=disabled',
    'HAOCHAT_DOCUMENT_OFFICE_ADAPTER=disabled'
)
[IO.File]::WriteAllLines($environment, $lines, [Text.UTF8Encoding]::new($false))
[ordered]@{schemaVersion='haochat.drill-environment.v1';status='CREATED';environmentFile=$environment;
    project=$ProjectName;bindPort=$BindPort;prometheusPort=$PrometheusPort} | ConvertTo-Json -Compress
