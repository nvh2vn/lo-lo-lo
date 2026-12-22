@echo off
rem Kiem tra dang nhap / phan quyen / ket PUK (khong can the). Can JDK 17.
setlocal
if "%JDK17%"=="" set "JDK17=C:\Program Files\Microsoft\jdk-17.0.20.101-hotspot"
call "%~dp0build.bat" || exit /b 1
cd /d "%~dp0.."
if not exist tests\out mkdir tests\out
"%JDK17%\bin\javac" -encoding UTF-8 -cp host-application\out -d tests\out tests\AuthTest.java || exit /b 1
"%JDK17%\bin\java" -Dfile.encoding=UTF-8 -Djava.awt.headless=true -cp "tests\out;host-application\out" AuthTest
