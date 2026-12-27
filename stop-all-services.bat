@echo off
echo ========================================
echo Stopping All SOA Services
echo ========================================
echo.

echo Stopping only processes listening on SOA ports 9000-9003...
powershell -ExecutionPolicy Bypass -File "%~dp0kill-ports.ps1"
