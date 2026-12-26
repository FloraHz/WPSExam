@echo off
setlocal
cd /d "%~dp0"
set "JAVA=java.exe"
if exist "%JAVA_HOME%\bin\java.exe" set "JAVA=%JAVA_HOME%\bin\java.exe"
if not exist "dist\wps-exam.jar" (
  echo Missing dist\wps-exam.jar. Extract the full ZIP package before running.
  pause
  exit /b 1
)
title WPS Exam - Teacher
echo Local demo: http://127.0.0.1:8080/  - Wait for the Started message.
"%JAVA%" -Dfile.encoding=UTF-8 -jar "dist\wps-exam.jar" %*
set "CODE=%ERRORLEVEL%"
if not "%CODE%"=="0" (
  echo Launch failed. Check Java 17 or newer, permissions, and port availability.
  pause
)
exit /b %CODE%
