@echo off
rem Test lop database. Can: docker compose up -d (container musicbox_mysql healthy) va host-application\db.properties.
set JDK=C:\Program Files\Microsoft\jdk-17.0.20.101-hotspot
call "%~dp0build.bat" || exit /b 1
cd /d "%~dp0.."
if not exist tests\out mkdir tests\out
"%JDK%\bin\javac" -encoding UTF-8 -cp "host-application\out;host-application\lib\*" -d tests\out tests\DbTest.java || exit /b 1
"%JDK%\bin\java" -Dfile.encoding=UTF-8 -cp "tests\out;host-application\out;host-application\lib\*" DbTest
