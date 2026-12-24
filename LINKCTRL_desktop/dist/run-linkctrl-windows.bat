@echo off
title LINKCTRL Desktop
echo Starting LINKCTRL Desktop...
where java >nul 2>nul
if %errorlevel%==0 (
  java -jar "%~dp0LINKCTRL-Desktop.jar"
) else (
  echo Java not found. Please install Java 8+ from https://adoptium.net and try again.
  pause
)
