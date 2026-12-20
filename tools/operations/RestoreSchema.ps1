# Pure validation shared by the isolated restore drill and the offline asset checks.
function Test-HaoChatRestoredSchema {
    param([string]$ManifestVersion, [string]$Summary)
    if ($ManifestVersion -cne '44' -or $Summary -cne '44|0|44|44|1') { return $false }
    return $true
}
