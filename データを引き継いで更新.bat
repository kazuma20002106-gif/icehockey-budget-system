@echo off
setlocal EnableExtensions EnableDelayedExpansion
pushd "%~dp0"

echo =========================================
echo Budget System - UPDATE (carry over data)
echo =========================================
if exist "%~dp0batch-messages-update-start.txt" type "%~dp0batch-messages-update-start.txt"
echo.

rem Expected version of this (new) package. Prevents running the batch from a wrong/mismatched ZIP.
set "EXPECTED_VERSION=v1.12"

rem File names of the sibling batch files this script drives. Kept in variables
rem so the Japanese file names never need to be embedded in a nested command line.
set "START_BAT_NAME=作業開始.bat"
set "BACKUP_BAT_NAME=データのバックアップ.bat"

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
if not exist "%NEWROOT%%START_BAT_NAME%" goto :fail_selfcheck
if not exist "%NEWROOT%%BACKUP_BAT_NAME%" goto :fail_selfcheck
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

rem ===== B. Find the previous-version sibling folder (Docker is NOT touched here) =====
rem Only a folder placed next to the new version's own folder is considered, and
rem only when there is exactly one valid candidate. There is no folder picker any
rem more: if zero or two-or-more valid candidates are found, this batch stops here
rem without starting Docker Desktop, without touching the previous version, and
rem without creating .env/backups in the new version.

for %%A in ("%NEWROOT_NOSLASH%") do set "PARENT_DIR=%%~dpA"
set "PARENT_DIR_NOSLASH=%PARENT_DIR%"
if "%PARENT_DIR_NOSLASH:~-1%"=="\" set "PARENT_DIR_NOSLASH=%PARENT_DIR_NOSLASH:~0,-1%"

set "CANDIDATE_COUNT=0"
set "CANDIDATE_1="

rem Each sibling folder is handed to :process_candidate via a plain %1 call
rem argument (not delayed-expansion !CUR!), so a literal ! or & in a folder
rem name cannot be misread as delayed-expansion or command syntax.
for /d %%D in ("%PARENT_DIR_NOSLASH%\*") do call :process_candidate "%%~fD"

if not "%CANDIDATE_COUNT%"=="1" (
    if exist "%NEWROOT%batch-messages-update-no-sibling.txt" type "%NEWROOT%batch-messages-update-no-sibling.txt"
    goto :end_no_sibling
)

set "OLDROOT=%CANDIDATE_1%"

:old_root_decided

rem ===== Locate Docker CLI (same safe method as the other batch files) =====
rem Reached only after exactly one previous-version candidate was confirmed above.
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

rem ===== Check Docker Engine reachability, starting Docker Desktop if needed (same as start-batch, wait up to 60 seconds) =====
"%DOCKER_CLI%" version >nul 2>nul
if not errorlevel 1 goto :engine_ready

echo Cannot reach Docker Engine yet. Trying to start it...
if not exist "%LOCALAPPDATA%\Programs\DockerDesktop\Docker Desktop.exe" (
    echo [ERROR] Docker Desktop application was not found.
    goto :fail
)
start "" "%LOCALAPPDATA%\Programs\DockerDesktop\Docker Desktop.exe"

set "ENGINE_WAIT_COUNT=0"
:engine_wait_loop
set /a ENGINE_WAIT_COUNT+=1
timeout /t 3 /nobreak >nul
"%DOCKER_CLI%" version >nul 2>nul
if not errorlevel 1 goto :engine_ready
if %ENGINE_WAIT_COUNT% GEQ 20 (
    echo [ERROR] Could not reach Docker Engine within 60 seconds.
    goto :fail
)
goto :engine_wait_loop

:engine_ready

rem ===== C. Make sure the old version can be backed up, and prove that it was =====

cd /d "%OLDROOT%"

set "OLD_DB_RUNNING="
for /f "usebackq delims=" %%S in (`"%DOCKER_CLI%" compose ps --status running --services 2^>nul`) do (
    if /I "%%S"=="db" set "OLD_DB_RUNNING=1"
)

if not defined OLD_DB_RUNNING (
    call "%OLDROOT%\%START_BAT_NAME%"
    if errorlevel 1 (
        echo [ERROR] Failed to start the previous version.
        cd /d "%NEWROOT%"
        goto :fail
    )
)

rem Record the most recent backup file's name AND size before running the backup
rem (the name is not shown on screen). Both are compared against the post-backup
rem state below, so a new backup is still recognized as new/updated even if its
rem file name happens to collide with the previous newest file, for example when
rem two backups are created within the same second.
set "OLD_BACKUP_BEFORE="
set "OLD_BACKUP_BEFORE_SIZE=0"
if exist "backups\backup_*.sql" (
    for /f "usebackq delims=" %%F in (`dir /b /o-d /a-d "backups\backup_*.sql" 2^>nul`) do (
        if not defined OLD_BACKUP_BEFORE (
            set "OLD_BACKUP_BEFORE=%%F"
            for %%Z in ("backups\%%F") do set "OLD_BACKUP_BEFORE_SIZE=%%~zZ"
        )
    )
)

call "%OLDROOT%\%BACKUP_BAT_NAME%"
set "BACKUP_RC=%ERRORLEVEL%"

set "OLD_BACKUP_AFTER="
set "OLD_BACKUP_AFTER_SIZE=0"
if exist "backups\backup_*.sql" (
    for /f "usebackq delims=" %%F in (`dir /b /o-d /a-d "backups\backup_*.sql" 2^>nul`) do (
        if not defined OLD_BACKUP_AFTER (
            set "OLD_BACKUP_AFTER=%%F"
            for %%Z in ("backups\%%F") do set "OLD_BACKUP_AFTER_SIZE=%%~zZ"
        )
    )
)

rem Success requires: the backup script itself reported success, a newest backup
rem file exists, it is not 0 bytes, AND it is either a different file from before
rem or the same file name with a different size (created-or-updated, per spec).
set "BACKUP_OK="
if defined OLD_BACKUP_AFTER (
    if not "%OLD_BACKUP_AFTER_SIZE%"=="0" (
        if not "%OLD_BACKUP_AFTER%"=="%OLD_BACKUP_BEFORE%" set "BACKUP_OK=1"
        if not "%OLD_BACKUP_AFTER_SIZE%"=="%OLD_BACKUP_BEFORE_SIZE%" set "BACKUP_OK=1"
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
        for %%F in ("backups\!NEW_BACKUP_LATEST!") do if "%%~zF"=="0" set "COPY_OK="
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

call "%NEWROOT%%START_BAT_NAME%"
if errorlevel 1 (
    echo [ERROR] Failed to start the new version.
    "%DOCKER_CLI%" compose down
    echo [ERROR] The new version has been stopped so the previous version can be restarted if needed.
    if exist "%NEWROOT%batch-messages-update-copy-recovery.txt" type "%NEWROOT%batch-messages-update-copy-recovery.txt"
    goto :fail
)

echo.
if exist "%NEWROOT%batch-messages-update-success.txt" type "%NEWROOT%batch-messages-update-success.txt"
timeout /t 3 /nobreak >nul
popd
endlocal
exit /b 0

:end_no_sibling
echo Please keep this window open and check the messages above.
pause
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
rem :process_candidate <absolute folder path>
rem Excludes the new version's own folder, then validates the rest via
rem :validate_candidate. Updates CANDIDATE_COUNT / CANDIDATE_1 using only
rem percent expansion (no !VAR!), so special characters in the folder
rem name are never re-interpreted.
rem ===================================================================
:process_candidate
set "CUR=%~1"
if /I "%CUR%"=="%NEWROOT_NOSLASH%" exit /b 0
call :validate_candidate "%CUR%"
if not "%VALID_RESULT%"=="1" exit /b 0
set /a CANDIDATE_COUNT+=1
if %CANDIDATE_COUNT%==1 set "CANDIDATE_1=%CUR%"
exit /b 0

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
if not exist "%VC_DIR%\%START_BAT_NAME%" goto :validate_candidate_done
if not exist "%VC_DIR%\%BACKUP_BAT_NAME%" goto :validate_candidate_done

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
