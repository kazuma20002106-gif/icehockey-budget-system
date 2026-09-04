@echo off
setlocal EnableExtensions EnableDelayedExpansion
pushd "%~dp0"

echo =========================================
echo Budget System - UPDATE (carry over data)
echo =========================================
if exist "%~dp0batch-messages-update-start.txt" type "%~dp0batch-messages-update-start.txt"
echo.

rem Expected version of this (new) package. Prevents running the batch from a wrong/mismatched ZIP.
set "EXPECTED_VERSION=v1.11"

rem ===== A. Self-check of the new package (nothing is changed if this fails) =====

set "NEWROOT=%~dp0"
set "NEWROOT_NOSLASH=%NEWROOT%"
if "%NEWROOT_NOSLASH:~-1%"=="\" set "NEWROOT_NOSLASH=%NEWROOT_NOSLASH:~0,-1%"

if exist "%NEWROOT%.env" (
    if exist "%NEWROOT%batch-messages-update-noop.txt" type "%NEWROOT%batch-messages-update-noop.txt"
    goto :end_noop
)

if not exist "%NEWROOT%.env.example" goto :fail_selfcheck
if not exist "%NEWROOT%compose.yaml" goto :fail_selfcheck
if not exist "%NEWROOT%作業開始.bat" goto :fail_selfcheck
if not exist "%NEWROOT%データのバックアップ.bat" goto :fail_selfcheck
if not exist "%NEWROOT%src\main\resources\application.properties" goto :fail_selfcheck
goto :selfcheck_ok

:fail_selfcheck
echo [ERROR] Required files are missing in the new package. Please check that the ZIP was extracted correctly.
goto :fail

:selfcheck_ok

rem Version check (prevents a mismatched ZIP from proceeding)
set "FOUND_VERSION="
for /f "usebackq tokens=1,* delims==" %%A in ("%NEWROOT%src\main\resources\application.properties") do (
    if /I "%%A"=="app.version" set "FOUND_VERSION=%%B"
)
if not "%FOUND_VERSION%"=="%EXPECTED_VERSION%" (
    echo [ERROR] The version of this package does not match what was expected.
    goto :fail
)

rem ===== Locate Docker CLI (same safe method as the other batch files) =====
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

"%DOCKER_CLI%" version >nul 2>nul
if errorlevel 1 (
    echo [ERROR] Cannot reach Docker Engine. Please start Docker Desktop and run this again.
    goto :fail
)

rem ===== B. Decide the old-version candidate folder =====

for %%A in ("%NEWROOT_NOSLASH%") do set "PARENT_DIR=%%~dpA"
set "PARENT_DIR_NOSLASH=%PARENT_DIR%"
if "%PARENT_DIR_NOSLASH:~-1%"=="\" set "PARENT_DIR_NOSLASH=%PARENT_DIR_NOSLASH:~0,-1%"

set "CANDIDATE_COUNT=0"
set "CANDIDATE_1="

for /d %%D in ("%PARENT_DIR_NOSLASH%\*") do (
    set "CUR=%%~fD"
    if /I not "!CUR!"=="%NEWROOT_NOSLASH%" (
        call :validate_candidate "!CUR!"
        if "!VALID_RESULT!"=="1" (
            set /a CANDIDATE_COUNT+=1
            if "!CANDIDATE_COUNT!"=="1" set "CANDIDATE_1=!CUR!"
        )
    )
)

if "%CANDIDATE_COUNT%"=="1" (
    set "OLDROOT=%CANDIDATE_1%"
    goto :old_root_decided
)

rem 0 or 2+ candidates: always ask via the folder picker (never auto-select).
set "INITIAL_DIR=%PARENT_DIR_NOSLASH%"
set "FBD_RESULT="
for /f "usebackq delims=" %%P in (`powershell.exe -NoProfile -STA -Command "Add-Type -AssemblyName System.Windows.Forms; $f = New-Object System.Windows.Forms.FolderBrowserDialog; $f.Description = 'Select the folder of the previous version to update from.'; $f.SelectedPath = $env:INITIAL_DIR; if ($f.ShowDialog() -eq [System.Windows.Forms.DialogResult]::OK) { Write-Output $f.SelectedPath } else { exit 1 }"`) do set "FBD_RESULT=%%P"

if not defined FBD_RESULT (
    if exist "%NEWROOT%batch-messages-update-cancelled.txt" type "%NEWROOT%batch-messages-update-cancelled.txt"
    goto :end_noop
)

set "SELECTED=%FBD_RESULT%"
if "%SELECTED:~-1%"=="\" set "SELECTED=%SELECTED:~0,-1%"

if /I "%SELECTED%"=="%NEWROOT_NOSLASH%" (
    echo [ERROR] The new version's own folder cannot be selected.
    goto :fail
)
if /I "%SELECTED%"=="%PARENT_DIR_NOSLASH%" (
    echo [ERROR] This folder cannot be selected. Please select the folder that directly contains the previous version.
    goto :fail
)
echo %SELECTED%| findstr /r "^[A-Za-z]:$" >nul
if not errorlevel 1 (
    echo [ERROR] A drive root cannot be selected.
    goto :fail
)
if "%SELECTED:~0,2%"=="\\" (
    echo [ERROR] A network location cannot be selected.
    goto :fail
)

call :validate_candidate "%SELECTED%"
if not "%VALID_RESULT%"=="1" (
    echo [ERROR] The selected folder was not recognized as a previous version of this tool.
    goto :fail
)

set "OLDROOT=%SELECTED%"

:old_root_decided

rem ===== C. Make sure the old version can be backed up, and prove that it was =====

cd /d "%OLDROOT%"

set "OLD_DB_RUNNING="
for /f "usebackq delims=" %%S in (`"%DOCKER_CLI%" compose ps --status running --services 2^>nul`) do (
    if /I "%%S"=="db" set "OLD_DB_RUNNING=1"
)

if not defined OLD_DB_RUNNING (
    call "%OLDROOT%\作業開始.bat"
    if errorlevel 1 (
        echo [ERROR] Failed to start the previous version.
        cd /d "%NEWROOT%"
        goto :fail
    )
)

rem Record the most recent backup file name before running the backup (not shown on screen).
set "OLD_BACKUP_BEFORE="
if exist "backups\backup_*.sql" (
    for /f "usebackq delims=" %%F in (`dir /b /o-d /a-d "backups\backup_*.sql" 2^>nul`) do (
        if not defined OLD_BACKUP_BEFORE set "OLD_BACKUP_BEFORE=%%F"
    )
)

call "%OLDROOT%\データのバックアップ.bat"
set "BACKUP_RC=%ERRORLEVEL%"

set "OLD_BACKUP_AFTER="
if exist "backups\backup_*.sql" (
    for /f "usebackq delims=" %%F in (`dir /b /o-d /a-d "backups\backup_*.sql" 2^>nul`) do (
        if not defined OLD_BACKUP_AFTER set "OLD_BACKUP_AFTER=%%F"
    )
)

set "BACKUP_OK="
if defined OLD_BACKUP_AFTER (
    if not "%OLD_BACKUP_AFTER%"=="%OLD_BACKUP_BEFORE%" (
        for %%F in ("backups\%OLD_BACKUP_AFTER%") do if not "%%~zF"=="0" set "BACKUP_OK=1"
    )
)
if not "%BACKUP_RC%"=="0" set "BACKUP_OK="

if not defined BACKUP_OK (
    echo [ERROR] Could not confirm a new backup of the previous version. The previous version was NOT stopped.
    cd /d "%NEWROOT%"
    goto :fail
)

rem ===== D. Stop, carry over data, and start the new version =====

"%DOCKER_CLI%" compose down
if errorlevel 1 (
    echo [ERROR] Failed to stop the previous version.
    cd /d "%NEWROOT%"
    goto :fail
)

cd /d "%NEWROOT%"

if not exist "backups" mkdir "backups"

set "COPY_OK=1"

robocopy "%OLDROOT%\backups" "%NEWROOT%backups" *.sql /R:1 /W:1 >nul
set "ROBOCOPY_RC=%ERRORLEVEL%"
if %ROBOCOPY_RC% GEQ 2 set "COPY_OK="

if defined COPY_OK (
    set "NEW_BACKUP_LATEST="
    for /f "usebackq delims=" %%F in (`dir /b /o-d /a-d "backups\backup_*.sql" 2^>nul`) do (
        if not defined NEW_BACKUP_LATEST set "NEW_BACKUP_LATEST=%%F"
    )
    if defined NEW_BACKUP_LATEST (
        for %%F in ("backups\%NEW_BACKUP_LATEST%") do if "%%~zF"=="0" set "COPY_OK="
    ) else (
        set "COPY_OK="
    )
)

if not defined COPY_OK (
    echo [ERROR] Failed to carry over the backup. The new version will not be started.
    if exist "%NEWROOT%batch-messages-update-copy-recovery.txt" type "%NEWROOT%batch-messages-update-copy-recovery.txt"
    goto :fail
)

copy /y "%OLDROOT%\.env" "%NEWROOT%.env" >nul
if errorlevel 1 (
    echo [ERROR] Failed to carry over the connection settings. The new version will not be started.
    if exist "%NEWROOT%batch-messages-update-copy-recovery.txt" type "%NEWROOT%batch-messages-update-copy-recovery.txt"
    goto :fail
)
set "NEW_ENV_SIZE=0"
if exist "%NEWROOT%.env" (
    for %%F in ("%NEWROOT%.env") do set "NEW_ENV_SIZE=%%~zF"
)
if "%NEW_ENV_SIZE%"=="0" (
    echo [ERROR] Failed to carry over the connection settings. The new version will not be started.
    if exist "%NEWROOT%batch-messages-update-copy-recovery.txt" type "%NEWROOT%batch-messages-update-copy-recovery.txt"
    del /f /q "%NEWROOT%.env" >nul 2>nul
    goto :fail
)

call "%NEWROOT%作業開始.bat"
if errorlevel 1 (
    echo [ERROR] Failed to start the new version. It will not be retried automatically.
    goto :fail
)

echo.
if exist "%NEWROOT%batch-messages-update-success.txt" type "%NEWROOT%batch-messages-update-success.txt"
timeout /t 3 /nobreak >nul
popd
endlocal
exit /b 0

:end_noop
popd
endlocal
exit /b 0

:fail
echo.
if exist "%NEWROOT%batch-messages-update-fail.txt" type "%NEWROOT%batch-messages-update-fail.txt"
echo Please keep this window open and check the messages above.
pause
popd
endlocal
exit /b 1

rem ===================================================================
rem :validate_candidate <absolute folder path>
rem Result goes into VALID_RESULT (1 = valid / empty = invalid).
rem Conditions:
rem   - .env / compose.yaml / start-batch / backup-batch all exist
rem   - compose.yaml contains this product's fixed identifiers
rem   - .env is not 0 bytes
rem ===================================================================
:validate_candidate
set "VC_DIR=%~1"
set "VALID_RESULT="

if not exist "%VC_DIR%\.env" goto :validate_candidate_done
if not exist "%VC_DIR%\compose.yaml" goto :validate_candidate_done
if not exist "%VC_DIR%\作業開始.bat" goto :validate_candidate_done
if not exist "%VC_DIR%\データのバックアップ.bat" goto :validate_candidate_done

set "VC_ENV_SIZE=0"
for %%F in ("%VC_DIR%\.env") do set "VC_ENV_SIZE=%%~zF"
if "%VC_ENV_SIZE%"=="0" goto :validate_candidate_done

findstr /C:"budget-pilot-db-data" "%VC_DIR%\compose.yaml" >nul 2>nul
if errorlevel 1 goto :validate_candidate_done
findstr /C:"budget-pilot-net" "%VC_DIR%\compose.yaml" >nul 2>nul
if errorlevel 1 goto :validate_candidate_done
findstr /C:"db-pilot-data" "%VC_DIR%\compose.yaml" >nul 2>nul
if errorlevel 1 goto :validate_candidate_done

set "VALID_RESULT=1"

:validate_candidate_done
exit /b 0
