@echo off
rem Thin wrapper so the gate can be run as scripts\verify.bat (forwards args to verify.ps1).
setlocal
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0verify.ps1" %*
exit /b %ERRORLEVEL%
