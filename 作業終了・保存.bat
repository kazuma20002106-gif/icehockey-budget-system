@echo off
setlocal EnableExtensions
pushd "%~dp0"

echo =========================================
echo Budget System - STOP AND SAVE
echo =========================================
if exist "%~dp0batch-messages-stop.txt" type "%~dp0batch-messages-stop.txt"
echo.

rem ===== 1. Locate Docker CLI (PATH first, then default full path) =====
rem "where docker" (no extension) can match a non-exe shim ahead of docker.exe
rem and break quoted invocation, so we always look for docker.exe explicitly.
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

rem ===== 2. If Engine is unreachable, we cannot safely identify what to stop =====
"%DOCKER_CLI%" version >nul 2>nul
if errorlevel 1 (
    echo [ERROR] Cannot reach Docker Engine.
    echo Please check that Docker Desktop is running, then run this again.
    goto :fail
)

rem ===== 3. Stop while keeping data (never add -v) =====
echo Stopping the system. Your data will be kept...
"%DOCKER_CLI%" compose down
if errorlevel 1 (
    echo [ERROR] Failed to stop the system.
    goto :fail
)

echo.
echo Stopped. Your data will still be there next time.
timeout /t 5 /nobreak >nul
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
