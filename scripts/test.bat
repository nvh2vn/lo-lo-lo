@echo off
rem Test khong can database: quy tac, tai khoan, anh, va applet tren 1 the gia lap MOI (cong 9121, khong dung the demo).
setlocal
if "%JDK17%"=="" set "JDK17=C:\Program Files\Microsoft\jdk-17.0.20.101-hotspot"
call "%~dp0build-tests.bat" || exit /b 1
set "RUN="%JDK17%\bin\java" -Dfile.encoding=UTF-8 -Djava.awt.headless=true -cp "tests\out;host-application\out;host-application\lib\*""
for %%T in (ProfileTest RuleTest AuthTest PhotoTest) do %RUN% %%T || exit /b 1
%RUN% SimCards smart_card_music_box\bin\smart_card\javacard\smart_card.cap 1 9121 CardFlowTest 9121 || exit /b 1
echo.
echo TAT CA BAI TEST DAT
