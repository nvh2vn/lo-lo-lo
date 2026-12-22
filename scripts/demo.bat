@echo off
rem Mo demo: bat the gia lap o cua so rieng roi mo app. scripts\demo.bat [so the, mac dinh 3]
setlocal
if "%JDK17%"=="" set "JDK17=C:\Program Files\Microsoft\jdk-17.0.20.101-hotspot"
call "%~dp0build-tests.bat" || exit /b 1
rem Da build xong o tren nen cua so the khong build lai (tranh hai noi ghi cung thu muc out).
set SKIPBUILD=1
start "The gia lap Music Box - KHONG DONG" "%~dp0sim.bat" %~1
cd /d "%~dp0..\host-application"
"%JDK17%\bin\java" -cp "out;lib\*" musicbox.Main
