[CmdletBinding()]
param(
    [string]$Repository = 'HatCat33/HaoChat',
    [ValidateSet('private')]
    [string]$Visibility = 'private',
    [string]$CommitMessage = 'docs: publish HaoChat private repository baseline',
    [switch]$ValidateOnly,
    [switch]$ConfirmPublish
)

$ErrorActionPreference = 'Stop'
$projectRoot = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path

function Invoke-Git {
    param([Parameter(ValueFromRemainingArguments = $true)][string[]]$Arguments)
    & git @Arguments
    if ($LASTEXITCODE -ne 0) {
        throw "Git command failed: git $($Arguments -join ' ')"
    }
}

function Assert-Command {
    param([string]$Name)
    if (-not (Get-Command $Name -ErrorAction SilentlyContinue)) {
        throw "Required command is not available: $Name"
    }
}

if (-not $ValidateOnly -and -not $ConfirmPublish) {
    throw 'This script publishes to GitHub. Review docs/GITHUB_PUBLISH_GUIDE.md, then rerun with -ConfirmPublish.'
}
if ($ValidateOnly -and $ConfirmPublish) {
    throw 'Choose either -ValidateOnly or -ConfirmPublish, not both.'
}

Push-Location $projectRoot
try {
    Assert-Command git
    Assert-Command gh

    & gh auth status --hostname github.com
    if ($LASTEXITCODE -ne 0) {
        throw 'GitHub CLI is not authenticated. Run gh auth login first.'
    }

    $branch = (& git branch --show-current).Trim()
    if ($branch -ne 'master') {
        throw "Expected branch master, but current branch is '$branch'."
    }

    $forbiddenTracked = @(& git ls-files | Where-Object {
        $_ -match '(^|/)(target|\.tools|\.idea|\.vscode|__pycache__)/' -or
        $_ -match '(^|/)\.env($|\.)' -and $_ -ne '.env.example' -or
        $_ -match '\.(log|pem|key|p12|pfx|hprof|pyc|pyo|pyd)$' -or
        $_ -match '(^|/)(hs_err_pid|replay_pid)'
    })
    if ($forbiddenTracked.Count -gt 0) {
        throw "Forbidden tracked files detected:`n$($forbiddenTracked -join "`n")"
    }

    $ignoredProbe = @(
        'target/', '.tools/', '.idea/', 'hs_err_pid17300.log', 'replay_pid35392.log'
    )
    foreach ($probe in $ignoredProbe) {
        & git check-ignore -q $probe
        if ($LASTEXITCODE -ne 0) {
            throw "Expected ignored path is not protected by .gitignore: $probe"
        }
    }

    $planRepo = Join-Path $projectRoot 'docs\PROJECT_PLAN_M1.md'
    $planUser = 'C:\Users\m1839\OneDrive\桌面\ch\我的公司\即时通讯软件\HaoChat项目计划_M1.md'
    if (-not (Test-Path -LiteralPath $planUser)) {
        throw "User-view project plan is missing: $planUser"
    }
    $repoPlanHash = (Get-FileHash -Algorithm SHA256 -LiteralPath $planRepo).Hash
    $userPlanHash = (Get-FileHash -Algorithm SHA256 -LiteralPath $planUser).Hash
    if ($repoPlanHash -ne $userPlanHash) {
        throw 'The repository and user-view project plans differ. Synchronize them before publishing.'
    }

    $publishFiles = @(& git ls-files --cached --others --exclude-standard)
    $forbiddenPending = @($publishFiles | Where-Object {
        $_ -match '(^|/)(target|\.tools|\.idea|\.vscode|__pycache__)/' -or
        $_ -match '(^|/)\.env($|\.)' -and $_ -ne '.env.example' -or
        $_ -match '\.(log|pem|key|p12|pfx|hprof|pyc|pyo|pyd)$' -or
        $_ -match '(^|/)(hs_err_pid|replay_pid)'
    })
    if ($forbiddenPending.Count -gt 0) {
        throw "Forbidden publish candidates detected:`n$($forbiddenPending -join "`n")"
    }

    $secretPatterns = @(
        '-----BEGIN (RSA |EC |OPENSSH )?PRIVATE KEY-----',
        'gh[pousr]_[A-Za-z0-9]{20,}',
        'AKIA[0-9A-Z]{16}'
    )
    $secretHits = [System.Collections.Generic.List[string]]::new()
    foreach ($publishFile in $publishFiles) {
        $fullPath = Join-Path $projectRoot $publishFile
        if (-not (Test-Path -LiteralPath $fullPath -PathType Leaf)) { continue }
        try {
            $content = Get-Content -LiteralPath $fullPath -Raw -ErrorAction Stop
            foreach ($pattern in $secretPatterns) {
                if ($content -match $pattern) {
                    $secretHits.Add($publishFile)
                    break
                }
            }
        } catch {
            # Filename and ignore checks still apply to non-text files.
        }
    }
    if ($secretHits.Count -gt 0) {
        throw "Potential secrets detected in publish candidates (contents suppressed):`n$($secretHits -join "`n")"
    }

    & git diff --check
    if ($LASTEXITCODE -ne 0) {
        throw 'Working tree changes contain whitespace errors.'
    }

    if ($ValidateOnly) {
        Write-Host 'Validation passed. No files were staged, committed, or uploaded.'
        Write-Host "Repository target: https://github.com/$Repository"
        Write-Host "Visibility: PRIVATE"
        Write-Host "Publish candidate count: $($publishFiles.Count)"
        return
    }

    Invoke-Git add --all

    $forbiddenStaged = @(& git diff --cached --name-only --diff-filter=ACMR | Where-Object {
        $_ -match '(^|/)(target|\.tools|\.idea|\.vscode|__pycache__)/' -or
        $_ -match '(^|/)\.env($|\.)' -and $_ -ne '.env.example' -or
        $_ -match '\.(log|pem|key|p12|pfx|hprof|pyc|pyo|pyd)$' -or
        $_ -match '(^|/)(hs_err_pid|replay_pid)'
    })
    if ($forbiddenStaged.Count -gt 0) {
        Invoke-Git restore --staged -- $forbiddenStaged
        throw "Forbidden staged files detected and unstaged:`n$($forbiddenStaged -join "`n")"
    }

    & git diff --cached --check
    if ($LASTEXITCODE -ne 0) {
        throw 'Staged changes contain whitespace errors.'
    }

    $stagedFiles = @(& git diff --cached --name-only --diff-filter=ACMR)
    if ($stagedFiles.Count -eq 0) {
        Write-Host 'No new changes to commit; the current HEAD will be published.'
    }

    & git diff --cached --quiet
    if ($LASTEXITCODE -eq 1) {
        Invoke-Git commit -m $CommitMessage
    } elseif ($LASTEXITCODE -ne 0) {
        throw 'Unable to inspect staged changes.'
    }

    & gh repo view $Repository --json nameWithOwner,visibility,url *> $null
    if ($LASTEXITCODE -ne 0) {
        & gh repo create $Repository --private --source . --remote origin
        if ($LASTEXITCODE -ne 0) {
            throw "Unable to create private GitHub repository $Repository."
        }
    } else {
        $repoInfo = & gh repo view $Repository --json nameWithOwner,visibility,url | ConvertFrom-Json
        if ($repoInfo.visibility -ne 'PRIVATE') {
            throw "Refusing to publish because $Repository is not private."
        }
        $expectedRemote = "https://github.com/$Repository.git"
        $origin = (& git remote get-url origin 2>$null)
        if ($LASTEXITCODE -ne 0) {
            Invoke-Git remote add origin $expectedRemote
        } elseif ($origin.Trim() -ne $expectedRemote) {
            throw "Existing origin '$($origin.Trim())' does not match '$expectedRemote'."
        }
    }

    Invoke-Git push --set-upstream origin master

    $remoteInfo = & gh repo view $Repository --json nameWithOwner,visibility,url,defaultBranchRef | ConvertFrom-Json
    if ($remoteInfo.visibility -ne 'PRIVATE') {
        throw 'Post-publish verification failed: repository is not private.'
    }
    $head = (& git rev-parse HEAD).Trim()
    $remoteHead = (& git ls-remote origin refs/heads/master).Split("`t")[0]
    if ($head -ne $remoteHead) {
        throw 'Post-publish verification failed: remote master does not match local HEAD.'
    }

    Write-Host "Published successfully: $($remoteInfo.url)"
    Write-Host "Visibility: $($remoteInfo.visibility)"
    Write-Host "Commit: $head"
} finally {
    Pop-Location
}