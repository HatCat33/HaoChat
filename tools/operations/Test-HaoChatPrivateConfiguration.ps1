[CmdletBinding()]
param(
    [Parameter(Mandatory)] [string]$EnvironmentFile,
    [switch]$Observability
)

$ErrorActionPreference = 'Stop'
$projectRoot = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
$projectPrefix = $projectRoot.TrimEnd('\') + '\'
$composeFile = Join-Path $projectRoot 'deploy\private\compose.private.yaml'
$resolvedEnv = (Resolve-Path -LiteralPath $EnvironmentFile).Path
if ($resolvedEnv.StartsWith($projectPrefix, [StringComparison]::OrdinalIgnoreCase)) {
    throw 'Private environment files must remain outside the repository.'
}
$entries = @{}
Get-Content -LiteralPath $resolvedEnv | ForEach-Object {
    if ($_ -match '^\s*([^#][^=]*)=(.*)$') { $entries[$matches[1].Trim()] = $matches[2].Trim() }
}
$required = @('HAOCHAT_COMPOSE_PROJECT_NAME','HAOCHAT_APP_IMAGE','HAOCHAT_SECRETS_DIR',
    'HAOCHAT_PUBLIC_BASE_URL','HAOCHAT_TRUSTED_PROXY_HOPS','HAOCHAT_INSTANCE_ID')
foreach ($name in $required) {
    if (-not $entries.ContainsKey($name) -or [string]::IsNullOrWhiteSpace($entries[$name])) {
        throw "Missing required setting: $name"
    }
}
if ($entries.HAOCHAT_APP_IMAGE -notmatch '(^sha256:[a-fA-F0-9]{64}$|^.+@sha256:[a-fA-F0-9]{64}$)') {
    throw 'HAOCHAT_APP_IMAGE must use an immutable local image ID or registry manifest digest.'
}
if ($entries.HAOCHAT_PUBLIC_BASE_URL -notmatch '^https://[^/\s]+') {
    throw 'HAOCHAT_PUBLIC_BASE_URL must be an external HTTPS URL.'
}
if ($entries.HAOCHAT_COMPOSE_PROJECT_NAME -notmatch '^haochat-[a-z0-9-]{4,48}$') {
    throw 'HAOCHAT_COMPOSE_PROJECT_NAME must be a unique haochat-* name.'
}
$secrets = [IO.Path]::GetFullPath($entries.HAOCHAT_SECRETS_DIR)
if ($secrets.StartsWith($projectPrefix, [StringComparison]::OrdinalIgnoreCase)) {
    throw 'HAOCHAT_SECRETS_DIR must be outside the repository.'
}
foreach ($file in @('db_password','redis_password','metrics_token','open_platform_signing_master_key','bootstrap_token',
        'rtc_turn_shared_secret','office_callback_secret')) {
    $path = Join-Path $secrets $file
    if (-not (Test-Path -LiteralPath $path -PathType Leaf)) { throw "Missing secret file: $file" }
    $length = (Get-Content -LiteralPath $path -Raw).Trim().Length
    $minimum = if ($file -in @('metrics_token','open_platform_signing_master_key','bootstrap_token',
            'rtc_turn_shared_secret','office_callback_secret')) { 32 } else { 16 }
    if ($length -lt $minimum) { throw "Secret file is shorter than its minimum: $file" }
}
. (Join-Path $PSScriptRoot 'IntegrationSettings.ps1')
Assert-HaoChatIntegrationSettings $entries $secrets
$arguments = @('compose','--env-file',$resolvedEnv,'-f',$composeFile)
$channels = @(
    @{ Name='device-code'; Keys=@('HAOCHAT_DEVICE_CODE_WEBHOOK_URL'); Secret='device_code_webhook_token' },
    @{ Name='login-code'; Keys=@('HAOCHAT_EMAIL_CODE_WEBHOOK_URL','HAOCHAT_PHONE_CODE_WEBHOOK_URL'); Secret='verification_webhook_token' }
)
foreach ($channel in $channels) {
    if ($entries.ContainsKey(('HAOCHAT_' + $channel.Secret.ToUpperInvariant()))) {
        throw 'Delivery tokens must use external secret files.'
    }
    $enabled = $false
    foreach ($key in $channel.Keys) {
        if ([string]::IsNullOrWhiteSpace($entries[$key])) { continue }
        if (-not (Test-HaoChatHttpsSetting $entries[$key])) {
            throw "Invalid HTTPS delivery address for $key"
        }
        $enabled = $true
    }
    if ($enabled) {
        $file = Join-Path $secrets $channel.Secret
        if (-not (Test-HaoChatServiceSecretFile $file)) {
            throw "Delivery secret missing or too short for $($channel.Name)"
        }
        $arguments += @('-f', (Join-Path $projectRoot "deploy/private/compose.$($channel.Name).yaml"))
    }
}
if ($Observability) { $arguments += @('--profile','observability') }
$arguments += 'config'
& docker @arguments | Out-Null
if ($LASTEXITCODE -ne 0) { throw 'docker compose config failed.' }
[ordered]@{schemaVersion='haochat.private-config.v1';status='READY';project=$entries.HAOCHAT_COMPOSE_PROJECT_NAME;
    observability=[bool]$Observability} | ConvertTo-Json -Compress
