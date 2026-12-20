@echo off
setlocal
chcp 65001 >nul
node "%~dp0tunnel\cli.mjs" %*
exit /b %errorlevel%
