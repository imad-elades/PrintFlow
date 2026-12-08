@echo off
setlocal EnableExtensions EnableDelayedExpansion
chcp 65001 >nul

cd /d "%~dp0"

where python >nul 2>&1
if errorlevel 1 (
    echo [ERREUR] Python est introuvable dans le PATH.
    pause
    exit /b 1
)

if not exist ".env" (
    echo [ERREUR] Fichier .env introuvable a la racine du projet.
    echo Copiez .env.example vers .env et renseignez TWIN_BOT_PASSWORD.
    pause
    exit /b 1
)

set "PF_GATEWAY=http://localhost:8080"
set "PF_KEYCLOAK=http://localhost:9080"
set "PF_REALM=PRINTFLOW"
set "PF_CLIENT=printflow-cli"
set "TWIN_BOT_USER=twin-site"
set "TWIN_BOT_PASSWORD="
set "TWIN_ADMIN_KEY="

for /f "usebackq tokens=1,* delims==" %%A in (".env") do (
    set "K=%%A"
    set "V=%%B"
    if not "!K!"=="" if not "!K:~0,1!"=="#" (
        if "!K!"=="TWIN_BOT_USER" set "TWIN_BOT_USER=!V!"
        if "!K!"=="TWIN_BOT_PASSWORD" set "TWIN_BOT_PASSWORD=!V!"
        if "!K!"=="TWIN_ADMIN_KEY" set "TWIN_ADMIN_KEY=!V!"
    )
)

if "%TWIN_BOT_PASSWORD%"=="" (
    echo [ERREUR] TWIN_BOT_PASSWORD est vide dans .env.
    pause
    exit /b 1
)

if "%TWIN_ADMIN_KEY%"=="" (
    for /f %%I in ('powershell -NoProfile -Command "[guid]::NewGuid().ToString('N')"') do set "TWIN_ADMIN_KEY=%%I"
)

set "PF_USER=%TWIN_BOT_USER%"
set "PF_PASSWORD=%TWIN_BOT_PASSWORD%"
set "TWIN_URL=http://127.0.0.1:8100"
set "TWIN_KEY=%TWIN_ADMIN_KEY%"

echo ============================================================
echo   PrintFlow - Demarrage Twin-Site (:8100) + Workshop-Sim (:8200)
echo ============================================================
echo   Gateway  : %PF_GATEWAY%
echo   Keycloak : %PF_KEYCLOAK%
echo   Compte   : %PF_USER%
echo.

start "PrintFlow Twin-Site (:8100)" cmd /k "set PORT=8100& python twin-site\server.py"
timeout /t 2 /nobreak >nul
start "PrintFlow Workshop-Sim (:8200)" cmd /k "set PORT=8200& set BIND=127.0.0.1& python workshop-sim\server.py"
timeout /t 2 /nobreak >nul

echo Serveurs lances dans deux fenetres separees :
echo   - Simulateur d'atelier (sans cle requise) : http://127.0.0.1:8200/
echo   - Panneau Twin-Site                         : http://127.0.0.1:8100/
echo   - Cle X-Twin-Key de cette session           : %TWIN_ADMIN_KEY%
echo.
echo Ouverture de http://127.0.0.1:8200/ dans le navigateur...
start "" "http://127.0.0.1:8200/"
echo Fermez les deux fenetres ouvertes pour arreter les serveurs.
pause
