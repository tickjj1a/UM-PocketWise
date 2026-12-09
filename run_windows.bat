@echo off
title UM PocketWise - Student Budget & Subscriptions Server
cd /d "%~dp0"
echo ===================================================
echo   Compiling UM PocketWise (100%% Pure Java)...
echo ===================================================
if not exist out mkdir out
dir /s /b src\*.java > sources.txt
javac -d out @sources.txt
del sources.txt
if errorlevel 1 (
  echo.
  echo [ERROR] Compilation failed. Make sure JDK 17+ is installed.
  pause
  exit /b 1
)
echo.
echo Starting server on http://localhost:8085 ...
start "" "http://localhost:8085"
java -cp out server.AppServer 8085
pause
