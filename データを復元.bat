@echo off
setlocal EnableExtensions EnableDelayedExpansion
pushd "%~dp0"

echo =========================================
echo Budget System - RESTORE
echo =========================================
if exist "%~dp0batch-messages-restore.txt" type "%~dp0batch-messages-restore.txt"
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

rem ===== 4. List backups\*.sql (numbered, name+ext only, no user-typed path accepted) =====
if not exist "backups" mkdir "backups"

set "COUNT=0"
for %%F in ("backups\*.sql") do (
    set /a COUNT+=1
    set "FILE_!COUNT!=%%~nxF"
)

if "%COUNT%"=="0" (
    echo No backup files were found in the backups folder.
    goto :fail
)

echo.
echo Available backups:
for /l %%I in (1,1,%COUNT%) do (
    echo   %%I. !FILE_%%I!
)
echo.
echo Enter the number to restore, or 0 to cancel.
set /p "CHOICE=Number: "

if not defined CHOICE goto :cancelled
if "%CHOICE%"=="0" goto :cancelled

echo %CHOICE%| findstr /r "^[1-9][0-9]*$" >nul
if errorlevel 1 (
    echo Invalid input. Nothing was changed.
    goto :cancelled
)
if %CHOICE% GTR %COUNT% (
    echo Invalid number. Nothing was changed.
    goto :cancelled
)

set "SELECTED=!FILE_%CHOICE%!"
set "SELECTED_PATH=backups\%SELECTED%"

if not exist "%SELECTED_PATH%" (
    echo [ERROR] The selected file no longer exists.
    goto :fail
)
set "SELECTED_SIZE=0"
for %%F in ("%SELECTED_PATH%") do set "SELECTED_SIZE=%%~zF"
if "%SELECTED_SIZE%"=="0" (
    echo [ERROR] The selected file is empty. Nothing was changed.
    goto :fail
)

echo.
echo You selected: %SELECTED%
echo This will REPLACE the current data with this backup.
echo Type yes (all lowercase) to proceed, or anything else to cancel.
set /p "CONFIRM=Confirm: "
if not "%CONFIRM%"=="yes" goto :cancelled

rem ===== 4.5 Cycle46 NG-38 provisional safety stop (restore temporarily disabled) =====
rem A serious restore defect was found: leftover child-table rows from a newer version
rem (e.g. toll detail rows) can survive an older backup's restore and get silently
rem reattached to an unrelated activity through ID reuse. Until a safe restore design
rem passes Dex re-audit, stop here before stopping the app, taking a backup, or touching
rem any data. The Japanese explanation is in batch-messages-restore-halt.txt (CP932),
rem kept out of this file to avoid mixed-encoding breakage in cmd.exe parsing.
echo.
if exist "%~dp0batch-messages-restore-halt.txt" type "%~dp0batch-messages-restore-halt.txt"
goto :restore_disabled

rem ===== 5. Stop the app only (never stop or touch db here) =====
echo.
echo Stopping the app before restore...
"%DOCKER_CLI%" compose stop app
if errorlevel 1 (
    echo [ERROR] Failed to stop the app. Restore was NOT performed.
    goto :fail
)

rem ===== 6. Mandatory pre-restore backup. If this fails, restore MUST NOT proceed. =====
set "TS="
for /f "usebackq delims=" %%T in (`powershell.exe -NoProfile -Command "Get-Date -Format yyyyMMdd_HHmmss"`) do set "TS=%%T"
if not defined TS (
    echo [ERROR] Failed to generate a timestamp. Restore was NOT performed.
    echo The app is still stopped. Please contact the administrator.
    goto :fail
)

set "PRE_BACKUP_FILE=backups\backup_before_restore_%TS%.sql"
echo Creating a safety backup of the current data before restore...

"%DOCKER_CLI%" compose cp "%~dp0scripts\db-dump.sh" db:/tmp/db-dump.sh
if errorlevel 1 (
    echo [ERROR] Failed to prepare the safety-backup script. Restore was NOT performed.
    echo The app is still stopped. Please contact the administrator.
    goto :fail
)

"%DOCKER_CLI%" compose exec -T db sh /tmp/db-dump.sh > "%PRE_BACKUP_FILE%"
set "PRE_RC=%ERRORLEVEL%"

set "PRE_SIZE=0"
if exist "%PRE_BACKUP_FILE%" (
    for %%F in ("%PRE_BACKUP_FILE%") do set "PRE_SIZE=%%~zF"
)

if not "%PRE_RC%"=="0" (
    echo [ERROR] The safety backup failed. Restore was NOT performed.
    echo The app is still stopped. Please contact the administrator.
    if exist "%PRE_BACKUP_FILE%" del /f /q "%PRE_BACKUP_FILE%" >nul 2>nul
    goto :fail
)
if "%PRE_SIZE%"=="0" (
    echo [ERROR] The safety backup is empty. Restore was NOT performed.
    echo The app is still stopped. Please contact the administrator.
    if exist "%PRE_BACKUP_FILE%" del /f /q "%PRE_BACKUP_FILE%" >nul 2>nul
    goto :fail
)

echo Safety backup created: %PRE_BACKUP_FILE%

rem ===== 7. Restore (SQL content is never echoed) =====
echo Restoring, please wait...
"%DOCKER_CLI%" compose cp "%~dp0scripts\db-restore.sh" db:/tmp/db-restore.sh
if errorlevel 1 (
    echo [ERROR] Failed to prepare the restore script.
    echo The safety backup is available at: %PRE_BACKUP_FILE%
    echo The app is still stopped. Please contact the administrator.
    goto :fail
)

"%DOCKER_CLI%" compose exec -T db sh /tmp/db-restore.sh < "%SELECTED_PATH%"
if errorlevel 1 (
    echo [ERROR] Restore failed. It was NOT retried automatically.
    echo The safety backup is available at: %PRE_BACKUP_FILE%
    echo The app is still stopped. Please contact the administrator.
    goto :fail
)

echo Restore complete.

rem ===== 8. Start the app again (report start failure separately from restore result) =====
"%DOCKER_CLI%" compose start app
if errorlevel 1 (
    echo [ERROR] Restore succeeded, but failed to start the app.
    echo Please contact the administrator.
    goto :fail
)

echo The app has been restarted.
timeout /t 3 /nobreak >nul
popd
endlocal
exit /b 0

:cancelled
echo.
echo Cancelled. Nothing was changed.
popd
endlocal
exit /b 0

:restore_disabled
echo.
echo Nothing was changed. The app was not stopped. No backup was taken.
echo Please keep this window open and contact the administrator.
pause
popd
endlocal
exit /b 1

:fail
echo.
echo Please keep this window open and check the messages above.
echo If needed, contact the administrator with a screenshot of this window.
pause
popd
endlocal
exit /b 1
