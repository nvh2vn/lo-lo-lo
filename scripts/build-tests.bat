@echo off
rem Dung chung cho cac script test va sim.bat: build app, applet (neu chua co CAP), cong cu bat the, bai test.
if "%SKIPBUILD%"=="1" exit /b 0
call "%~dp0build.bat" || exit /b 1
cd /d "%~dp0.."
if not exist "smart_card_music_box\bin\smart_card\javacard\smart_card.cap" call scripts\build-applet.bat || exit /b 1
cd /d "%~dp0.."
if not exist tests\out mkdir tests\out
"%JDK17%\bin\javac" -encoding UTF-8 -cp "host-application\out;host-application\lib\*" -d tests\out tools\SimCards.java tests\*.java || exit /b 1
