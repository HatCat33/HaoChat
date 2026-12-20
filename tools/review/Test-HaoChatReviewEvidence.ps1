[CmdletBinding()]
param()

# Offline only. Never invoke the launcher, read demo accounts, or start/stop services here.
$ErrorActionPreference = 'Stop'
$launcher = Join-Path $PSScriptRoot 'Start-HaoChatReview.ps1'
$tokens = $null
$issues = $null
$ast = [Management.Automation.Language.Parser]::ParseFile($launcher, [ref]$tokens, [ref]$issues)
if ($issues.Count) { throw 'Review launcher syntax failed.' }
$settings = @{}
foreach ($step in $ast.EndBlock.Statements) {
    if ($step -is [Management.Automation.Language.AssignmentStatementAst]) {
        $settings[$step.Left.Extent.Text] = $step.Right.Extent.Text
    }
}
if ($settings['$logDirectory'] -ne "'F:\HaoChat-LocalData\user-review'" -or
    $settings['$stdoutPath'] -ne 'Join-Path $logDirectory "haochat.out.log"' -or
    $settings['$stderrPath'] -ne 'Join-Path $logDirectory "haochat.err.log"') {
    throw 'Review stdout and stderr must stay in the external review directory.'
}
$source = $ast.Extent.Text
if ($source.Contains('-XX:+HeapDumpOnOutOfMemoryError') -or
    !$source.Contains('-XX:ErrorFile=$logDirectory\hs_err_pid%p.log')) {
    throw 'Review JVM diagnostics must not automatically dump application memory.'
}
$pom = [xml](Get-Content -LiteralPath (Join-Path $PSScriptRoot '..\..\pom.xml') -Raw -Encoding utf8)
$plugins = $pom.project.build.plugins.plugin
$surefire = $plugins | Where-Object artifactId -eq 'maven-surefire-plugin'
$jacoco = $plugins | Where-Object artifactId -eq 'jacoco-maven-plugin'
$report = $jacoco.executions.execution | Where-Object id -eq 'coverage-report'
if ($surefire.configuration.reportsDirectory -ne '${surefire.reportsDirectory}' -or
    $report.configuration.outputDirectory -ne '${haochat.coverageDirectory}') {
    throw 'External evidence properties must be mapped to their Maven plugin settings.'
}
foreach ($name in 'surefire.reportsDirectory', 'jacoco.destFile', 'jacoco.dataFile', 'haochat.coverageDirectory') {
    if (!$source.Contains('-D' + $name + '=$evidence\')) { throw "Missing external setting: $name" }
}
'PASS review evidence configuration (static only)'
