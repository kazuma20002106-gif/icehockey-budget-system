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

rem File names of the sibling batch files this script drives. Kept in variables
rem (instead of literal filenames inside quoted strings passed to PowerShell)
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

rem ===== B. Decide the old-version candidate folder =====

for %%A in ("%NEWROOT_NOSLASH%") do set "PARENT_DIR=%%~dpA"
set "PARENT_DIR_NOSLASH=%PARENT_DIR%"
if "%PARENT_DIR_NOSLASH:~-1%"=="\" set "PARENT_DIR_NOSLASH=%PARENT_DIR_NOSLASH:~0,-1%"

set "CANDIDATE_COUNT=0"
set "CANDIDATE_1="

rem Each sibling folder is handed to :process_candidate via a plain %1 call
rem argument (not delayed-expansion !CUR!), so a literal ! or & in a folder
rem name cannot be misread as delayed-expansion or command syntax.
for /d %%D in ("%PARENT_DIR_NOSLASH%\*") do call :process_candidate "%%~fD"

if "%CANDIDATE_COUNT%"=="1" (
    set "OLDROOT=%CANDIDATE_1%"
    goto :old_root_decided
)

rem 0 or 2+ candidates: always ask via the folder picker (never auto-select).
rem The entire selection AND its validation (self / parent / drive root / network /
rem required-files check) happens inside PowerShell, which handles any character in
rem the chosen path safely as a .NET string. CMD never pipes the raw selected path
rem into another command and never re-parses it, so characters such as & or ! in a
rem folder name cannot be interpreted as command syntax. CMD only reads back a short
rem fixed-vocabulary ASCII verdict line from a result file.
set "SELECTION_RESULT_FILE=%NEWROOT%update_selection_result.txt"
if exist "%SELECTION_RESULT_FILE%" del /f /q "%SELECTION_RESULT_FILE%" >nul 2>nul

set "INITIAL_DIR=%PARENT_DIR_NOSLASH%"
set "SELF_DIR=%NEWROOT_NOSLASH%"
set "PARENT_DIR_ENV=%PARENT_DIR_NOSLASH%"
set "RESULT_FILE_ENV=%SELECTION_RESULT_FILE%"

powershell.exe -NoProfile -STA -Command "$ErrorActionPreference='Stop'; try { Add-Type -AssemblyName System.Windows.Forms; $initial=$env:INITIAL_DIR; $self=$env:SELF_DIR; $parent=$env:PARENT_DIR_ENV; $resultFile=$env:RESULT_FILE_ENV; $startName=$env:START_BAT_NAME; $backupName=$env:BACKUP_BAT_NAME; $f=New-Object System.Windows.Forms.FolderBrowserDialog; $f.Description='Select the folder of the previous version to update from.'; $f.SelectedPath=$initial; if ($f.ShowDialog() -ne [System.Windows.Forms.DialogResult]::OK) { Set-Content -Path $resultFile -Value 'CANCELLED' -Encoding ASCII; exit 0 }; $sel=$f.SelectedPath.TrimEnd('\'); if ($sel -ieq $self) { Set-Content -Path $resultFile -Value 'REJECT_SELF' -Encoding ASCII; exit 0 }; if ($sel -ieq $parent) { Set-Content -Path $resultFile -Value 'REJECT_PARENT' -Encoding ASCII; exit 0 }; $root=([System.IO.Path]::GetPathRoot($sel)).TrimEnd('\'); if ($sel -ieq $root) { Set-Content -Path $resultFile -Value 'REJECT_DRIVEROOT' -Encoding ASCII; exit 0 }; if ($sel.StartsWith('\\')) { Set-Content -Path $resultFile -Value 'REJECT_NETWORK' -Encoding ASCII; exit 0 }; $envFile=Join-Path $sel '.env'; $composeFile=Join-Path $sel 'compose.yaml'; $startBat=Join-Path $sel $startName; $backupBat=Join-Path $sel $backupName; $valid=(Test-Path -LiteralPath $envFile) -and (Test-Path -LiteralPath $composeFile) -and (Test-Path -LiteralPath $startBat) -and (Test-Path -LiteralPath $backupBat); if ($valid -and (Get-Item -LiteralPath $envFile).Length -eq 0) { $valid=$false }; if ($valid) { $c=Get-Content -LiteralPath $composeFile -Raw; if ($c -notmatch 'budget-pilot-db-data') { $valid=$false }; if ($c -notmatch 'budget-pilot-net') { $valid=$false }; if ($c -notmatch 'db-pilot-data') { $valid=$false } }; if (-not $valid) { Set-Content -Path $resultFile -Value 'REJECT_INVALID' -Encoding ASCII; exit 0 }; Set-Content -Path $resultFile -Value ('OK:' + $sel) -Encoding UTF8; exit 0 } catch { Set-Content -Path $env:RESULT_FILE_ENV -Value 'REJECT_INVALID' -Encoding ASCII; exit 1 }"

rem Read back with set /p (file-redirected input), not a for /f loop: for /f
rem substitutes the matched text directly into the command line before it is
rem evaluated, which can split on an embedded & even inside quotes. set /p
rem reads the whole line straight into the variable, so any character in a
rem validated path survives intact.
set "SELECTION_VERDICT="
if exist "%SELECTION_RESULT_FILE%" (
    set /p "SELECTION_VERDICT=" < "%SELECTION_RESULT_FILE%"
)
del /f /q "%SELECTION_RESULT_FILE%" >nul 2>nul

if not defined SELECTION_VERDICT (
    echo [ERROR] The folder selection could not be completed.
    goto :fail
)
if "%SELECTION_VERDICT%"=="CANCELLED" (
    if exist "%NEWROOT%batch-messages-update-cancelled.txt" type "%NEWROOT%batch-messages-update-cancelled.txt"
    goto :end_noop
)
if "%SELECTION_VERDICT%"=="REJECT_SELF" (
    echo [ERROR] The new version's own folder cannot be selected.
    goto :fail
)
if "%SELECTION_VERDICT%"=="REJECT_PARENT" (
    echo [ERROR] This folder cannot be selected. Please select the folder that directly contains the previous version.
    goto :fail
)
if "%SELECTION_VERDICT%"=="REJECT_DRIVEROOT" (
    echo [ERROR] A drive root cannot be selected.
    goto :fail
)
if "%SELECTION_VERDICT%"=="REJECT_NETWORK" (
    echo [ERROR] A network location cannot be selected.
    goto :fail
)
if "%SELECTION_VERDICT%"=="REJECT_INVALID" (
    echo [ERROR] The selected folder was not recognized as a previous version of this tool.
    goto :fail
)

set "OLDROOT=%SELECTION_VERDICT:~3%"

:old_root_decided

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

rem Record the most recent backup file name before running the backup (not shown on screen).
set "OLD_BACKUP_BEFORE="
if exist "backups\backup_*.sql" (
    for /f "usebackq delims=" %%F in (`dir /b /o-d /a-d "backups\backup_*.sql" 2^>nul`) do (
        if not defined OLD_BACKUP_BEFORE set "OLD_BACKUP_BEFORE=%%F"
    )
)

call "%OLDROOT%\%BACKUP_BAT_NAME%"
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
