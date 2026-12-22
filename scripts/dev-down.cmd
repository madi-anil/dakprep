@echo off
setlocal
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0dev-down.ps1" %*
exit /b %ERRORLEVEL%
