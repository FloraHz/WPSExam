@echo off
setlocal
cd /d "%~dp0"
set "JAVA=java.exe"
if exist "%JAVA_HOME%\bin\java.exe" set "JAVA=%JAVA_HOME%\bin\java.exe"
if not exist "dist\wps-exam.jar" (
  echo Please extract the complete teacher package first.
  pause
  exit /b 1
)
title WPS Exam - Classroom HTTPS 8443
"%JAVA%" -Dfile.encoding=UTF-8 -jar "dist\wps-exam.jar" --room
if errorlevel 1 pause
