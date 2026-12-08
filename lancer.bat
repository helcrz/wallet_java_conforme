@echo off
setlocal
cd /d "%~dp0" || exit /b 1

echo 1. Demonstration en EUR (scenario MSFT)
echo 2. Portefeuille Alpha Vantage
echo 3. Portefeuille Alpaca
choice /c 123 /n /m "Choisis le mode [1, 2 ou 3] : "
if errorlevel 4 exit /b 1
if errorlevel 3 goto alpaca
if errorlevel 2 goto alpha
if errorlevel 1 goto demo
exit /b 1

:demo
set "APCA_API_KEY_ID="
set "APCA_API_SECRET_KEY="
set "ALPHAVANTAGE_API_KEY="
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\maven.ps1 javafx:run
exit /b %ERRORLEVEL%

:alpha
set "APCA_API_KEY_ID="
set "APCA_API_SECRET_KEY="
powershell.exe -NoProfile -ExecutionPolicy Bypass -Command ^
    "$ErrorActionPreference = 'Stop';" ^
    "$env:ALPHAVANTAGE_API_KEY = [System.Net.NetworkCredential]::new('', (Read-Host 'Cle API Alpha Vantage' -AsSecureString)).Password;" ^
    "if ([string]::IsNullOrWhiteSpace($env:ALPHAVANTAGE_API_KEY)) { throw 'Renseigne la cle Alpha Vantage.' };" ^
    "& '.\maven.ps1' javafx:run; exit $LASTEXITCODE"
exit /b %ERRORLEVEL%

:alpaca
set "ALPHAVANTAGE_API_KEY="
powershell.exe -NoProfile -ExecutionPolicy Bypass -Command ^
    "$ErrorActionPreference = 'Stop';" ^
    "$env:APCA_API_KEY_ID = Read-Host 'Identifiant API Alpaca';" ^
    "$env:APCA_API_SECRET_KEY = [System.Net.NetworkCredential]::new('', (Read-Host 'Secret Alpaca' -AsSecureString)).Password;" ^
    "if ([string]::IsNullOrWhiteSpace($env:APCA_API_KEY_ID) -or [string]::IsNullOrWhiteSpace($env:APCA_API_SECRET_KEY)) { throw 'Renseigne les deux cles Alpaca pour ouvrir ce portefeuille.' };" ^
    "& '.\maven.ps1' javafx:run; exit $LASTEXITCODE"
exit /b %ERRORLEVEL%
