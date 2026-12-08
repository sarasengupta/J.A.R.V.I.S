@echo off
title React App Runner
echo ===================================================
echo Starting React Development Server...
echo The app will open in your browser automatically!
echo ===================================================
cd /d "%~dp0frontend"
set "PATH=C:\Program Files\nodejs;%PATH%"
call npm start
pause
