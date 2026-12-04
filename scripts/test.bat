@echo off
rem Test tren the that (simulator JCIDE dang chay, the MOI).
set JDK=C:\Program Files\Eclipse Adoptium\jdk-17.0.21.10002-hotspot
call "%~dp0build.bat" || exit /b 1
cd /d "%~dp0.."
if not exist tests\out mkdir tests\out
"%JDK%\bin\javac" -encoding UTF-8 -cp "host-application\out;host-application\lib\*" -d tests\out tests\CardFlowTest.java || exit /b 1
"%JDK%\bin\java" -Dfile.encoding=UTF-8 -cp "tests\out;host-application\out;host-application\lib\*" CardFlowTest
