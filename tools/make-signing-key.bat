@echo off
chcp 65001 >nul
title AiKeyBot - ключ подписи APK
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0make-signing-key.ps1"
echo.
pause
