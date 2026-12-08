@echo off
title React App Runner
echo Starting React Development Server...
cd /d "%~dp0"
set "PATH=C:\Program Files\nodejs;%PATH%"
call npm start
pause
