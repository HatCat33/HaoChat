[CmdletBinding()]
param(
    [Parameter(Mandatory)]
    [string]$ReferenceApk,
    [Parameter(Mandatory)]
    [string]$CandidateApk,
    [string]$AndroidSdk,
    [string]$EvidenceDirectory
)

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'Resolve-HaoChatAndroidSdk.ps1')

function Get-ApkEntryManifest {
    param([Parameter(Mandatory)][string]$Path)

    Add-Type -AssemblyName System.IO.Compression
    $archive = [System.IO.Compression.ZipFile]::OpenRead($Path)
    try {
        foreach ($entry in $archive.Entries | Sort-Object FullName) {
            $stream = $entry.Open()
            $sha256 = [System.Security.Cryptography.SHA256]::Create()
            try {
                $digest = [System.BitConverter]::ToString($sha256.ComputeHash($stream)).Replace('-', '')
            } finally {
                $sha256.Dispose()
                $stream.Dispose()
            }
            [pscustomobject]@{
                Name = $entry.FullName
                Length = $entry.Length
                CompressedLength = $entry.CompressedLength
                Sha256 = $digest
            }
        }
    } finally {
        $archive.Dispose()
    }
}

function Resolve-BuildTool {
    param(
        [Parameter(Mandatory)][string]$SdkRoot,
        [Parameter(Mandatory)][string]$FileName
    )

    $buildToolsRoot = Join-Path $SdkRoot 'build-tools'
    $tool = Get-ChildItem -LiteralPath $buildToolsRoot -Directory -ErrorAction SilentlyContinue |
        Sort-Object { try { [version]$_.Name } catch { [version]'0.0' } } -Descending |
        ForEach-Object { Join-Path $_.FullName $FileName } |
        Where-Object { Test-Path -LiteralPath $_ -PathType Leaf } |
        Select-Object -First 1
    if (-not $tool) {
        throw "Android build tool was not found: $FileName under $buildToolsRoot"
    }
    return $tool
}

function Invoke-ApkSignerCheck {
    param(
        [Parameter(Mandatory)][string]$ApkSigner,
        [Parameter(Mandatory)][string]$Path
    )

    $output = @(& $ApkSigner verify --verbose --print-certs $Path 2>&1)
    if ($LASTEXITCODE -ne 0) {
        throw "apksigner verification failed for $Path`n$($output -join [Environment]::NewLine)"
    }
    $digestLine = $output | Where-Object { $_ -match 'certificate SHA-256 digest:\s*([0-9a-fA-F]+)' } | Select-Object -First 1
    if (-not $digestLine) {
        throw "apksigner did not report a SHA-256 certificate digest for $Path"
    }
    [pscustomobject]@{
        Verified = $true
        CertificateSha256 = ([regex]::Match($digestLine, 'certificate SHA-256 digest:\s*([0-9a-fA-F]+)').Groups[1].Value).ToUpperInvariant()
        Output = $output
    }
}

function Invoke-ZipAlignCheck {
    param(
        [Parameter(Mandatory)][string]$ZipAlign,
        [Parameter(Mandatory)][string]$Path
    )

    $output = @(& $ZipAlign -c -P 16 -v 4 $Path 2>&1)
    [pscustomobject]@{
        Verified = $LASTEXITCODE -eq 0
        Output = $output
    }
}

$repositoryRoot = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
$ReferenceApk = (Resolve-Path -LiteralPath $ReferenceApk).Path
$CandidateApk = (Resolve-Path -LiteralPath $CandidateApk).Path
if ([string]::IsNullOrWhiteSpace($AndroidSdk)) {
    $AndroidSdk = Resolve-HaoChatAndroidSdk
}
if ([string]::IsNullOrWhiteSpace($EvidenceDirectory)) {
    $localDataRoot = if ($env:HAOCHAT_LOCAL_DATA_ROOT) { $env:HAOCHAT_LOCAL_DATA_ROOT } else { 'F:\HaoChat-LocalData' }
    $EvidenceDirectory = Join-Path (Join-Path $localDataRoot 'test-results\android-apk-identity') (Get-Date -Format 'yyyyMMdd-HHmmss')
}

$apkSigner = Resolve-BuildTool -SdkRoot $AndroidSdk -FileName 'apksigner.bat'
$zipAlign = Resolve-BuildTool -SdkRoot $AndroidSdk -FileName 'zipalign.exe'
New-Item -ItemType Directory -Path $EvidenceDirectory -Force | Out-Null

$referenceManifest = @(Get-ApkEntryManifest -Path $ReferenceApk)
$candidateManifest = @(Get-ApkEntryManifest -Path $CandidateApk)
$referenceManifest | Export-Csv -LiteralPath (Join-Path $EvidenceDirectory 'reference-entries.csv') -NoTypeInformation -Encoding utf8
$candidateManifest | Export-Csv -LiteralPath (Join-Path $EvidenceDirectory 'candidate-entries.csv') -NoTypeInformation -Encoding utf8

$referenceByName = @{}
$candidateByName = @{}
$referenceManifest | ForEach-Object { $referenceByName[$_.Name] = $_ }
$candidateManifest | ForEach-Object { $candidateByName[$_.Name] = $_ }
$allNames = @($referenceByName.Keys + $candidateByName.Keys | Sort-Object -Unique)
$differences = foreach ($name in $allNames) {
    $referenceEntry = $referenceByName[$name]
    $candidateEntry = $candidateByName[$name]
    if (-not $referenceEntry) {
        [pscustomobject]@{ Name = $name; Difference = 'CANDIDATE_ONLY'; ReferenceLength = $null; CandidateLength = $candidateEntry.Length; ReferenceSha256 = $null; CandidateSha256 = $candidateEntry.Sha256 }
    } elseif (-not $candidateEntry) {
        [pscustomobject]@{ Name = $name; Difference = 'REFERENCE_ONLY'; ReferenceLength = $referenceEntry.Length; CandidateLength = $null; ReferenceSha256 = $referenceEntry.Sha256; CandidateSha256 = $null }
    } elseif ($referenceEntry.Length -ne $candidateEntry.Length -or $referenceEntry.Sha256 -ne $candidateEntry.Sha256) {
        [pscustomobject]@{ Name = $name; Difference = 'CONTENT'; ReferenceLength = $referenceEntry.Length; CandidateLength = $candidateEntry.Length; ReferenceSha256 = $referenceEntry.Sha256; CandidateSha256 = $candidateEntry.Sha256 }
    }
}
@($differences) | Export-Csv -LiteralPath (Join-Path $EvidenceDirectory 'entry-differences.csv') -NoTypeInformation -Encoding utf8

$referenceSigner = Invoke-ApkSignerCheck -ApkSigner $apkSigner -Path $ReferenceApk
$candidateSigner = Invoke-ApkSignerCheck -ApkSigner $apkSigner -Path $CandidateApk
$referenceSigner.Output | Out-File -LiteralPath (Join-Path $EvidenceDirectory 'reference-apksigner.txt') -Encoding utf8
$candidateSigner.Output | Out-File -LiteralPath (Join-Path $EvidenceDirectory 'candidate-apksigner.txt') -Encoding utf8
$referenceAlignment = Invoke-ZipAlignCheck -ZipAlign $zipAlign -Path $ReferenceApk
$candidateAlignment = Invoke-ZipAlignCheck -ZipAlign $zipAlign -Path $CandidateApk
$referenceAlignment.Output | Out-File -LiteralPath (Join-Path $EvidenceDirectory 'reference-zipalign.txt') -Encoding utf8
$candidateAlignment.Output | Out-File -LiteralPath (Join-Path $EvidenceDirectory 'candidate-zipalign.txt') -Encoding utf8

$referenceFile = Get-Item -LiteralPath $ReferenceApk
$candidateFile = Get-Item -LiteralPath $CandidateApk
$referenceFileSha = (Get-FileHash -LiteralPath $ReferenceApk -Algorithm SHA256).Hash
$candidateFileSha = (Get-FileHash -LiteralPath $CandidateApk -Algorithm SHA256).Hash
$contentMatches = @($differences).Count -eq 0
$certificateMatches = $referenceSigner.CertificateSha256 -eq $candidateSigner.CertificateSha256
$alignmentValid = $referenceAlignment.Verified -and $candidateAlignment.Verified
$result = if ($contentMatches -and $certificateMatches -and $alignmentValid) { 'PASS_CONTENT_IDENTITY' } else { 'FAIL_CONTENT_IDENTITY' }

$summary = [ordered]@{
    capturedAt = (Get-Date).ToString('o')
    result = $result
    byteIdentity = $referenceFileSha -eq $candidateFileSha
    contentIdentity = $contentMatches
    signingCertificateIdentity = $certificateMatches
    zipAlignmentValid = $alignmentValid
    reference = [ordered]@{
        path = $ReferenceApk
        bytes = $referenceFile.Length
        fileSha256 = $referenceFileSha
        entryCount = $referenceManifest.Count
        certificateSha256 = $referenceSigner.CertificateSha256
        zipAligned16KiB = $referenceAlignment.Verified
    }
    candidate = [ordered]@{
        path = $CandidateApk
        bytes = $candidateFile.Length
        fileSha256 = $candidateFileSha
        entryCount = $candidateManifest.Count
        certificateSha256 = $candidateSigner.CertificateSha256
        zipAligned16KiB = $candidateAlignment.Verified
    }
    differingEntryCount = @($differences).Count
    interpretation = if ($result -eq 'PASS_CONTENT_IDENTITY' -and $referenceFileSha -ne $candidateFileSha) {
        'APK byte hashes differ, but ZIP entry content, signing certificate, and 16 KiB alignment checks match.'
    } elseif ($result -eq 'PASS_CONTENT_IDENTITY') {
        'APK files are byte-identical and pass content, signing certificate, and alignment checks.'
    } else {
        'One or more APK content identity checks failed. Review the evidence files before using the candidate.'
    }
}
$summary | ConvertTo-Json -Depth 5 | Out-File -LiteralPath (Join-Path $EvidenceDirectory 'summary.json') -Encoding utf8
$summary | ConvertTo-Json -Depth 5
Write-Host "Evidence: $EvidenceDirectory"
if ($result -ne 'PASS_CONTENT_IDENTITY') { exit 1 }
