@echo off
setlocal

if "%~2"=="" exit /b 64
set "triggerName=%~3"
if "%triggerName%"=="" set "triggerName=NightDevelop"

"%SystemRoot%\System32\WindowsPowerShell\v1.0\powershell.exe" -NoProfile -NonInteractive -ExecutionPolicy Bypass -File "%~dp0Invoke-HaoChatCodex.ps1" -TriggerName "%triggerName%" -FeatureCutoff "%~1" -HardCutoff "%~2"
exit /b %errorlevel%
