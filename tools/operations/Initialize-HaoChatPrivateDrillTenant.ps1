[CmdletBinding()]
param(
    [Parameter(Mandatory)] [string]$BaseUrl,
    [Parameter(Mandatory)] [string]$BootstrapTokenFile,
    [Parameter(Mandatory)] [string]$CredentialsOutput
)
$ErrorActionPreference = 'Stop'
$uri = [Uri]$BaseUrl
if ($uri.Host -notin @('127.0.0.1','localhost','::1')) { throw 'Drill bootstrap target must be loopback.' }
$token = (Get-Content -LiteralPath $BootstrapTokenFile -Raw).Trim()
if ($token.Length -lt 32) { throw 'Bootstrap token is missing or too short.' }
$buffer = [byte[]]::new(24)
$generator = [Security.Cryptography.RandomNumberGenerator]::Create()
try { $generator.GetBytes($buffer) } finally { $generator.Dispose() }
$password = ([BitConverter]::ToString($buffer) -replace '-', '').ToLowerInvariant()
$credentials = [ordered]@{tenantCode='ep18drill';username='load-admin';password=$password}
$body = [ordered]@{tenantCode=$credentials.tenantCode;tenantName='EP18 isolated drill';username=$credentials.username;
    displayName='Load Admin';password=$password} | ConvertTo-Json
$response = Invoke-RestMethod -Method Post -Uri "$($BaseUrl.TrimEnd('/'))/api/v1/identity/bootstrap" `
    -Headers @{'X-HaoChat-Bootstrap-Token'=$token;'X-Request-Id'='ep18-drill-bootstrap'} `
    -ContentType 'application/json' -Body $body
$output = [IO.Path]::GetFullPath($CredentialsOutput)
[IO.Directory]::CreateDirectory((Split-Path -Parent $output)) | Out-Null
[IO.File]::WriteAllText($output, ($credentials | ConvertTo-Json), [Text.UTF8Encoding]::new($false))
$token = $null; $password = $null
[ordered]@{schemaVersion='haochat.drill-bootstrap.v1';status='CREATED';tenantId=$response.tenantId;userId=$response.userId;
    credentialsFile=$output} | ConvertTo-Json -Compress
