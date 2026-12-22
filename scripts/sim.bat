@echo off
rem Bat the gia lap: scripts\sim.bat [so the, mac dinh 3, toi da 8]. Moi the o mot cong: 9101, 9102...
rem Giu cua so nay mo. Dong cua so = tat the va MAT du lieu tren the.
setlocal
if "%JDK17%"=="" set "JDK17=C:\Program Files\Microsoft\jdk-17.0.20.101-hotspot"
set "N=%~1"
if "%N%"=="" set N=3
call "%~dp0build-tests.bat" || exit /b 1
cd /d "%~dp0.."
"%JDK17%\bin\java" -cp tests\out;host-application\out SimCards smart_card_music_box\bin\smart_card\javacard\smart_card.cap %N%
