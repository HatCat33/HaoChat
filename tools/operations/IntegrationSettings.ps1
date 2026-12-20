# Offline checks only. Never print endpoint or credential values.
function Test-HaoChatHttpsSetting {
    param([string]$Value)
    $address = $null
    return ($Value -notmatch '[\s\\?#]' -and $Value -notmatch '^https://[^/]*:(/|$)' -and
        [Uri]::TryCreate($Value, [UriKind]::Absolute, [ref]$address) -and
        $address.Scheme -eq 'https' -and $address.Host -and -not $address.UserInfo -and
        $address.Port -gt 0 -and $Value -notmatch '^https://[^/]*@')
}

function Test-HaoChatServiceSecretFile {
    param([string]$Path)
    if (-not (Test-Path -LiteralPath $Path -PathType Leaf)) { return $false }
    $value = ([string](Get-Content -LiteralPath $Path -Raw)).TrimEnd([char[]]"`r`n")
    return ($value -cmatch '^[!-~]{32,}$' -and $value -notmatch 'change-me')
}

function Test-HaoChatIceList {
    param([string]$Value, [bool]$Relay)
    $items = $Value.Split(',')
    if ($items.Count -gt 32) { return $false }
    $tls = $false
    foreach ($entry in $items) {
        $item = $entry.Trim()
        if ($item.Length -gt 512 -or $item -cnotmatch '^(stuns?|turns?):(\[[0-9A-Fa-f:]+\]|[a-zA-Z0-9.-]+)(?::([0-9]+))?(?:\?transport=(tcp|udp))?$') { return $false }
        $scheme = $Matches[1]
        $serverName = $Matches[2]
        $port = $Matches[3]
        $transport = $Matches[4]
        if ([Uri]::CheckHostName($serverName) -eq [UriHostNameType]::Unknown) { return $false }
        if ($port -and ($port.Length -gt 5 -or [int]$port -lt 1 -or [int]$port -gt 65535)) { return $false }
        if ($Relay -ne $scheme.StartsWith('turn') -or ($transport -and -not $Relay)) { return $false }
        if ($scheme -ceq 'turns') {
            if ($transport -eq 'udp') { return $false }
            $tls = $true
        }
    }
    return (-not $Relay -or $tls)
}

function Assert-HaoChatIntegrationSettings {
    param([hashtable]$Settings, [string]$SecretDirectory)
    foreach ($key in @('HAOCHAT_RTC_TURN_SHARED_SECRET','HAOCHAT_DOCUMENT_OFFICE_CALLBACK_SECRET')) {
        if ($Settings.ContainsKey($key)) { throw 'Service credentials must use external secret files.' }
    }
    if ($Settings.HAOCHAT_DOCUMENT_OFFICE_ADAPTER -and $Settings.HAOCHAT_DOCUMENT_OFFICE_ADAPTER -cne 'disabled') {
        throw 'Office adapter unavailable.'
    }
    if ($Settings.HAOCHAT_DOCUMENT_OFFICE_ENDPOINT -and
        (-not (Test-HaoChatHttpsSetting $Settings.HAOCHAT_DOCUMENT_OFFICE_ENDPOINT) -or
         -not (Test-HaoChatServiceSecretFile (Join-Path $SecretDirectory 'office_callback_secret')))) {
        throw 'Invalid Office preparation settings.'
    }
    if (($Settings.HAOCHAT_RTC_ENABLED -and $Settings.HAOCHAT_RTC_ENABLED -cnotin @('true','false')) -or
        ($Settings.HAOCHAT_RTC_ADAPTER -and $Settings.HAOCHAT_RTC_ADAPTER -cnotin @('disabled','webrtc')) -or
        ($Settings.HAOCHAT_RTC_MEETING_ADAPTER -and $Settings.HAOCHAT_RTC_MEETING_ADAPTER -cne 'disabled')) {
        throw 'Invalid RTC adapter or switch.'
    }
    $ttl = $Settings.HAOCHAT_RTC_CREDENTIAL_TTL_SECONDS
    if ($ttl -and ($ttl -notmatch '^[0-9]{1,4}$' -or [int]$ttl -lt 60 -or [int]$ttl -gt 3600)) {
        throw 'Invalid RTC credential lifetime.'
    }
    if ($Settings.HAOCHAT_RTC_ENABLED -cne 'true') { return }
    $port = $Settings.HAOCHAT_RTC_PREFLIGHT_PORT
    if ($Settings.HAOCHAT_RTC_ADAPTER -cne 'webrtc' -or
        -not (Test-HaoChatIceList $Settings.HAOCHAT_RTC_STUN_URLS $false) -or
        -not (Test-HaoChatIceList $Settings.HAOCHAT_RTC_TURN_URLS $true) -or
        -not (Test-HaoChatServiceSecretFile (Join-Path $SecretDirectory 'rtc_turn_shared_secret')) -or
        [Uri]::CheckHostName([string]$Settings.HAOCHAT_RTC_PREFLIGHT_HOST) -eq [UriHostNameType]::Unknown -or
        ($port -and ($port -notmatch '^[0-9]{1,5}$' -or [int]$port -lt 1 -or [int]$port -gt 65535))) {
        throw 'Invalid RTC service settings.'
    }
}
