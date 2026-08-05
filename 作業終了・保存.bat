@echo off
setlocal EnableExtensions
chcp 65001 >nul
pushd "%~dp0"

echo =========================================
echo アイスホッケー収支報告システム - 作業終了・保存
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

rem ===== 2. Engineに到達できない場合は、停止対象を確認できないため中止する =====
"%DOCKER_CLI%" version >nul 2>nul
if errorlevel 1 (
    echo [エラー] Docker Engineへ接続できません。
    echo Docker Desktopが起動しているか確認してから、もう一度実行してください。
    goto :fail
)

rem ===== 3. データを残したまま停止する（-v等は絶対に付けない） =====
echo データを残したまま、システムを停止しています...
"%DOCKER_CLI%" compose down
if errorlevel 1 (
    echo [エラー] 停止処理に失敗しました。
    goto :fail
)

echo.
echo 停止しました。データは次回も残ります。
timeout /t 5 /nobreak >nul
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
