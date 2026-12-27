@echo off
title MulaiNgeClip Studio
echo ========================================
echo   Menjalankan MulaiNgeClip Studio...
echo   Buka browser: http://localhost:3000
echo ========================================
cd /d "%~dp0"
start "" "http://localhost:3000"
node server.js
pause
