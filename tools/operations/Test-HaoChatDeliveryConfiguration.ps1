[CmdletBinding()]
param([Parameter(Mandatory)] [string]$EvidenceDirectory)
$ErrorActionPreference = 'Stop'
$project = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path.TrimEnd('\')
$folder = [IO.Path]::GetFullPath($EvidenceDirectory).TrimEnd('\')
if (($folder + '\').StartsWith($project + '\', [StringComparison]::OrdinalIgnoreCase) -or
    (Test-Path -LiteralPath $folder)) { throw 'Choose a new external evidence directory.' }
$files = Join-Path $folder 'fixtures'
[IO.Directory]::CreateDirectory($files) | Out-Null
$base = @('HAOCHAT_COMPOSE_PROJECT_NAME=haochat-check-delivery',
    ('HAOCHAT_APP_IMAGE=sha256:' + ('0' * 64)), ('HAOCHAT_SECRETS_DIR=' + $files.Replace('\','/')),
    'HAOCHAT_PUBLIC_BASE_URL=https://chat.invalid','HAOCHAT_TRUSTED_PROXY_HOPS=1','HAOCHAT_INSTANCE_ID=check')
$fixture = 'not-a-real-service-' + ('x' * 36)
foreach ($name in @('db_password','redis_password','metrics_token','open_platform_signing_master_key',
        'bootstrap_token','rtc_turn_shared_secret','office_callback_secret')) {
    [IO.File]::WriteAllText((Join-Path $files $name), $fixture)
}
function Test-DeliveryModel([string]$CaseName, [string[]]$Extra, [string]$ExpectedFailure) {
    $path = Join-Path $folder ($CaseName + '.env')
    [IO.File]::WriteAllLines($path, [string[]]($base + $Extra), [Text.UTF8Encoding]::new($false))
    $message = ''
    try {
        $answer = & (Join-Path $PSScriptRoot 'Test-HaoChatPrivateConfiguration.ps1') -EnvironmentFile $path
        if (($answer | ConvertFrom-Json).status -ne 'READY' -or $answer -match $fixture) { throw 'Invalid result' }
    } catch { $message = $_.Exception.Message }
    if (($ExpectedFailure -and -not $message.StartsWith($ExpectedFailure)) -or
        (-not $ExpectedFailure -and $message) -or $message.Contains($fixture)) {
        throw "Unexpected outcome in $CaseName"
    }
    [ordered]@{name=$CaseName;passed=$true}
}
$device = 'HAOCHAT_DEVICE_CODE_WEBHOOK_URL=https://device.invalid/code'
$email = 'HAOCHAT_EMAIL_CODE_WEBHOOK_URL=https://email.invalid/code'
$phone = 'HAOCHAT_PHONE_CODE_WEBHOOK_URL=https://phone.invalid/code'
$rtc = @('HAOCHAT_RTC_ENABLED=true','HAOCHAT_RTC_ADAPTER=webrtc',
    'HAOCHAT_RTC_STUN_URLS=stun:rtc.invalid:3478', 'HAOCHAT_RTC_PREFLIGHT_HOST=rtc.invalid')
$relay = 'HAOCHAT_RTC_TURN_URLS=turns:rtc.invalid:5349?transport=tcp,turn:rtc.invalid:3478?transport=udp'
$records = @(
    Test-DeliveryModel 'office-inline' @('HAOCHAT_DOCUMENT_OFFICE_CALLBACK_SECRET=none') 'Service credentials must'
    Test-DeliveryModel 'office-disabled' @('HAOCHAT_DOCUMENT_OFFICE_ENDPOINT=https://office.invalid') ''
    Test-DeliveryModel 'office-unavailable' @('HAOCHAT_DOCUMENT_OFFICE_ADAPTER=vendor') 'Office adapter unavailable'
    Test-DeliveryModel 'office-http' @('HAOCHAT_DOCUMENT_OFFICE_ENDPOINT=http://office.invalid') 'Invalid Office'
    Test-DeliveryModel 'rtc-inline' @('HAOCHAT_RTC_TURN_SHARED_SECRET=none') 'Service credentials must'
    Test-DeliveryModel 'rtc-adapter' @('HAOCHAT_RTC_MEETING_ADAPTER=unknown') 'Invalid RTC adapter'
    Test-DeliveryModel 'rtc-ttl' @('HAOCHAT_RTC_CREDENTIAL_TTL_SECONDS=3601') 'Invalid RTC credential'
    Test-DeliveryModel 'rtc-no-tls' ($rtc + 'HAOCHAT_RTC_TURN_URLS=turn:rtc.invalid') 'Invalid RTC service'
    Test-DeliveryModel 'rtc-missing' $rtc 'Invalid RTC service'
    Test-DeliveryModel 'rtc-port' ($rtc + $relay + 'HAOCHAT_RTC_PREFLIGHT_PORT=65536') 'Invalid RTC service'
    Test-DeliveryModel 'rtc-udp' ($rtc + 'HAOCHAT_RTC_TURN_URLS=turns:rtc.invalid?transport=udp') 'Invalid RTC service'
    Test-DeliveryModel 'rtc-valid' ($rtc + $relay) ''
    Test-DeliveryModel 'rtc-ipv6' ($rtc + 'HAOCHAT_RTC_TURN_URLS=turns:[::1]:5349') ''
    Test-DeliveryModel 'empty-port' @('HAOCHAT_PHONE_CODE_WEBHOOK_URL=https://phone.invalid:') 'Invalid HTTPS'
    [IO.File]::WriteAllText((Join-Path $files 'verification_webhook_token'), ($fixture + ' '))
    Test-DeliveryModel 'token-space' @($email) 'Delivery secret missing'
    Test-DeliveryModel 'default' @() ''
    Test-DeliveryModel 'missing' @($device) 'Delivery secret missing'
    Test-DeliveryModel 'http' @('HAOCHAT_PHONE_CODE_WEBHOOK_URL=http://phone.invalid') 'Invalid HTTPS'
    Test-DeliveryModel 'inline' @('HAOCHAT_VERIFICATION_WEBHOOK_TOKEN=invalid') 'Delivery tokens must'
    Test-DeliveryModel 'query' @('HAOCHAT_EMAIL_CODE_WEBHOOK_URL=https://email.invalid/?id=1') 'Invalid HTTPS'
    [IO.File]::WriteAllText((Join-Path $files 'device_code_webhook_token'), $fixture)
    Test-DeliveryModel 'device' @($device) ''
    [IO.File]::WriteAllText((Join-Path $files 'verification_webhook_token'), 'short')
    Test-DeliveryModel 'short' @($phone) 'Delivery secret missing'
    [IO.File]::WriteAllText((Join-Path $files 'verification_webhook_token'), $fixture)
    Test-DeliveryModel 'email' @($email) ''
    Test-DeliveryModel 'phone' @($phone) ''
    Test-DeliveryModel 'combined' @($device,$email,$phone) ''
)
$records | ConvertTo-Json | Set-Content -LiteralPath (Join-Path $folder 'cases.json') -Encoding UTF8
Write-Output "Delivery configuration cases passed $($records.Count)"
