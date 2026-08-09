@echo off
setlocal EnableExtensions
pushd "%~dp0"

echo =========================================
echo Budget System - BACKUP
echo =========================================
if exist "%~dp0batch-messages-backup.txt" type "%~dp0batch-messages-backup.txt"
echo.

rem ===== 1. Locate Docker CLI =====
set "DOCKER_CLI="
where docker.exe >nul 2>nul
if not errorlevel 1 (
    set "DOCKER_CLI=docker.exe"
) else (
    if exist "%LOCALAPPDATA%\Programs\DockerDesktop\resources\bin\docker.exe" (
        set "DOCKER_CLI=%LOCALAPPDATA%\Programs\DockerDesktop\resources\bin\docker.exe"
    )
)
if not defined DOCKER_CLI (
    echo [ERROR] Docker command not found.
    echo Please check that Docker Desktop is installed.
    goto :fail
)

rem ===== 2. Check Docker Engine reachability =====
"%DOCKER_CLI%" version >nul 2>nul
if errorlevel 1 (
    echo [ERROR] Cannot reach Docker Engine.
    echo Please start Docker Desktop and run this again.
    goto :fail
)

rem ===== 3. Check the db service is running =====
set "DB_RUNNING="
for /f "usebackq delims=" %%S in (`"%DOCKER_CLI%" compose ps --status running --services 2^>nul`) do (
    if /I "%%S"=="db" set "DB_RUNNING=1"
)
if not defined DB_RUNNING (
    echo [ERROR] The db container is not running.
    echo Please run the start batch file first.
    goto :fail
)

rem ===== 4. Prepare backups folder and timestamp =====
if not exist "backups" mkdir "backups"

set "TS="
for /f "usebackq delims=" %%T in (`powershell.exe -NoProfile -Command "Get-Date -Format yyyyMMdd_HHmmss"`) do set "TS=%%T"
if not defined TS (
    echo [ERROR] Failed to generate a timestamp.
    goto :fail
)

set "BACKUP_NAME=backup_%TS%.sql"
set "BACKUP_FILE=backups\%BACKUP_NAME%"

rem ===== 5. Run the dump (password never appears on any command line) =====
echo Creating backup, please wait...
"%DOCKER_CLI%" compose cp "%~dp0scripts\db-dump.sh" db:/tmp/db-dump.sh
if errorlevel 1 (
    echo [ERROR] Failed to prepare the backup script inside the container.
    goto :fail
)

"%DOCKER_CLI%" compose exec -T db sh /tmp/db-dump.sh > "%BACKUP_FILE%"
set "DUMP_RC=%ERRORLEVEL%"

set "BACKUP_SIZE=0"
if exist "%BACKUP_FILE%" (
    for %%F in ("%BACKUP_FILE%") do set "BACKUP_SIZE=%%~zF"
)

if not "%DUMP_RC%"=="0" (
    echo [ERROR] The backup command failed.
    if exist "%BACKUP_FILE%" del /f /q "%BACKUP_FILE%" >nul 2>nul
    goto :fail
)
if "%BACKUP_SIZE%"=="0" (
    echo [ERROR] The backup file is empty.
    if exist "%BACKUP_FILE%" del /f /q "%BACKUP_FILE%" >nul 2>nul
    goto :fail
)

echo.
echo Backup complete.
echo File: %~dp0%BACKUP_FILE%
echo Please copy this file to a safe place (USB drive, cloud storage, etc).
timeout /t 3 /nobreak >nul
popd
endlocal
exit /b 0

:fail
echo.
echo Please keep this window open and check the messages above.
echo If needed, contact the administrator with a screenshot of this window.
pause
popd
endlocal
exit /b 1
