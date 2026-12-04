@echo off
rem Build desktop. Chay: scripts\build.bat   |  Build + mo UI: scripts\build.bat run
set JDK=C:\Program Files\Microsoft\jdk-17.0.20.101-hotspot
cd /d "%~dp0..\host-application"
if not exist out mkdir out
"%JDK%\bin\javac" -encoding UTF-8 -cp "lib\*" -d out src\musicbox\*.java || exit /b 1
if "%1"=="run" "%JDK%\bin\java" -cp "out;lib\*" musicbox.Main
