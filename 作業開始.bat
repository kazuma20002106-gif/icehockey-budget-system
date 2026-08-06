@echo off
setlocal EnableExtensions
pushd "%~dp0"

echo =========================================
echo Budget System - START
echo =========================================
if exist "%~dp0batch-messages-start.txt" type "%~dp0batch-messages-start.txt"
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

rem ===== 2. Check Docker Engine reachability (wait up to 60 seconds) =====
"%DOCKER_CLI%" version >nul 2>nul
if not errorlevel 1 goto :engine_ready

echo Cannot reach Docker Engine yet. Trying to start it...
if not exist "%LOCALAPPDATA%\Programs\DockerDesktop\Docker Desktop.exe" (
    echo [ERROR] Docker Desktop application was not found.
    echo Please start Docker Desktop and run this again.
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
    echo [ERROR] Please start Docker Desktop and run this again.
    goto :fail
)
goto :engine_wait_loop

:engine_ready
echo Connected to Docker Engine.

rem ===== 3. Copy .env.example to .env if missing (never overwrite existing .env) =====
if exist ".env" goto :env_ready
if not exist ".env.example" (
    echo [ERROR] .env.example was not found.
    goto :fail
)
copy /y ".env.example" ".env" >nul
if errorlevel 1 (
    echo [ERROR] Failed to create .env.
    goto :fail
)
echo .env was created (first run only).

:env_ready

rem ===== 4. Validate compose config =====
"%DOCKER_CLI%" compose config --quiet
if errorlevel 1 (
    echo [ERROR] Docker Compose config check failed. Please check .env.
    goto :fail
)

rem ===== 5. Start (wait until healthy) =====
echo Starting containers. Please wait...
"%DOCKER_CLI%" compose up -d --build --wait
if errorlevel 1 (
    echo [ERROR] Failed to start the system.
    goto :fail
)

rem ===== 6. Wait until the app answers HTTP 200 before opening the browser =====
rem compose --wait only waits for the container healthcheck, not for Spring
rem Boot to finish accepting HTTP requests, so we poll the app URL ourselves.
echo Waiting for the application to respond...
set "APP_WAIT_COUNT=0"
:app_wait_loop
powershell.exe -NoProfile -Command "try { $r = Invoke-WebRequest -UseBasicParsing -Uri 'http://127.0.0.1:18080/activity' -TimeoutSec 3 -ErrorAction Stop; if ($r.StatusCode -eq 200) { exit 0 } else { exit 1 } } catch { exit 1 }" >nul 2>nul
if not errorlevel 1 goto :app_ready
set /a APP_WAIT_COUNT+=1
if %APP_WAIT_COUNT% GEQ 30 (
    echo [ERROR] The application did not become ready within 60 seconds.
    goto :fail
)
timeout /t 2 /nobreak >nul
goto :app_wait_loop

:app_ready
rem ===== 7. Open the browser only after a successful HTTP 200 =====
start "" "http://localhost:18080"

echo.
echo Startup complete. The browser will open.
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
