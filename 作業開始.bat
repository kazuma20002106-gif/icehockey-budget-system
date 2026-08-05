@echo off
setlocal EnableExtensions
chcp 65001 >nul
pushd "%~dp0"

echo =========================================
echo アイスホッケー収支報告システム - 作業開始
echo =========================================
echo.

rem ===== 1. Docker CLIの場所を決める（PATH優先、無ければ既定フルパス） =====
rem "where docker"は拡張子なしファイル(WSL連携用シム等)を先にマッチし、
rem クォート付き呼び出し時にPATHEXT解決が働かず誤ったファイルを実行することがあるため、
rem 必ず docker.exe を明示的に探す。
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
    echo [エラー] Dockerコマンドが見つかりませんでした。
    echo Docker Desktopがインストールされているか確認してください。
    goto :fail
)

rem ===== 2. Docker Engineへ到達できるか確認する（最大60秒まで待つ） =====
"%DOCKER_CLI%" version >nul 2>nul
if not errorlevel 1 goto :engine_ready

echo Docker Engineへ接続できません。起動を試みます...
if not exist "%LOCALAPPDATA%\Programs\DockerDesktop\Docker Desktop.exe" (
    echo [エラー] Docker Desktop本体が見つかりませんでした。
    echo Docker Desktopを起動してからもう一度実行してください。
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
    echo [エラー] Docker Desktopを起動してからもう一度実行してください。
    goto :fail
)
goto :engine_wait_loop

:engine_ready
echo Docker Engineへ接続できました。

rem ===== 3. .env が無ければ .env.example からコピーする（既存.envは上書きしない） =====
if exist ".env" goto :env_ready
if not exist ".env.example" (
    echo [エラー] .env.example が見つかりません。
    goto :fail
)
copy /y ".env.example" ".env" >nul
if errorlevel 1 (
    echo [エラー] .env の作成に失敗しました。
    goto :fail
)
echo .env を作成しました（初回のみ）。

:env_ready

rem ===== 4. Compose設定の検証 =====
"%DOCKER_CLI%" compose config --quiet
if errorlevel 1 (
    echo [エラー] Docker Composeの設定確認に失敗しました。.envの記入漏れがないか確認してください。
    goto :fail
)

rem ===== 5. 起動（healthy/起動完了まで待つ） =====
echo コンテナを起動しています。しばらくお待ちください...
"%DOCKER_CLI%" compose up -d --build --wait
if errorlevel 1 (
    echo [エラー] システムの起動に失敗しました。
    goto :fail
)

rem ===== 6. 起動完了後だけブラウザを開く =====
start "" "http://localhost:18080"

echo.
echo 起動が完了しました。ブラウザで画面が開きます。
timeout /t 3 /nobreak >nul
popd
endlocal
exit /b 0

:fail
echo.
echo 画面を閉じずに表示を確認し、必要なら担当者へこの画面の写真を送ってください。
pause
popd
endlocal
exit /b 1
