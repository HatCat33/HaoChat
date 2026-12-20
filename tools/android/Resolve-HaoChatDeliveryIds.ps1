function Resolve-HaoChatDeliveryIds {
    [CmdletBinding()]
    param(
        [Parameter(Mandatory = $true)][AllowEmptyString()][string]$Session,
        [Parameter(Mandatory = $true)][string]$RepositoryRoot
    )

    # An explicit delivery heading is authoritative even if both required files are missing.
    $headings = [regex]::Matches($Session, '(?m)^##[ \t]+(HC-[A-Z0-9]+(?:-[A-Z0-9]+)+)(?=[ \t\r]|$)')
    $explicit = @($headings | ForEach-Object { $_.Groups[1].Value })
    $legacy = [regex]::Matches($Session, '(?<![A-Za-z0-9_-])HC-[A-Z0-9]+(?:-[A-Z0-9]+)*-UX\d+(?![A-Za-z0-9_-])') |
        ForEach-Object Value | Where-Object {
            (Test-Path -LiteralPath (Join-Path $RepositoryRoot "docs\acceptance\$_.md")) -or
            (Test-Path -LiteralPath (Join-Path $RepositoryRoot "docs\handoffs\$_-development.md"))
        }
    @($explicit) + @($legacy) | Where-Object { $_ } | Sort-Object -Unique
}

function Resolve-HaoChatReportId {
    param([Parameter(Mandatory = $true)][string]$FileName)
    if ($FileName -cmatch '^(HC-[A-Z0-9]+(?:-[A-Z0-9]+)+)-(?:ACCEPTANCE|REVERIFY)-\d{4}-\d{2}-\d{2}\.md$') {
        return $Matches[1]
    }
}

function Resolve-HaoChatConclusion {
    param([Parameter(Mandatory = $true)][AllowEmptyString()][string]$Content)
    # Read the declared status only. A blocked report can also list checks that passed.
    $fields = [regex]::Matches($Content, '(?m)^(?:[-*][ \t]+最终结论[：:]|##[ \t]+结论[ \t]*\r?\n(?:[ \t]*\r?\n)*)[ \t]*([^\r\n]*)')
    if ($fields.Count -ne 1) { return 'UNKNOWN' }
    $line = $fields[0].Groups[1].Value.Trim()
    if ($line -cmatch '^(?:\*\*)?(PASS|FAIL|BLOCKED)(?:\*\*)?[ \t]*(?:$|[（(：:。])') {
        return $Matches[1]
    }
    return 'UNKNOWN'
}
