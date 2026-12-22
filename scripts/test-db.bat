@echo off
rem Test database va nghiep vu tren MySQL TAM (container rieng, cong 3308, tu xoa khi xong) + 3 the gia lap (cong 9131-9133).
rem KHONG dung toi database that cua app. Can Docker dang chay.
setlocal
if "%JDK17%"=="" set "JDK17=C:\Program Files\Microsoft\jdk-17.0.20.101-hotspot"
call "%~dp0build-tests.bat" || exit /b 1
set "C=musicbox_dbtest"
docker run -d --rm --name %C% --tmpfs /var/lib/mysql -e MYSQL_ROOT_PASSWORD=test -e MYSQL_DATABASE=musicbox_test -e MYSQL_USER=musicbox -e MYSQL_PASSWORD=test -p 127.0.0.1:3308:3306 mysql:8.4 >nul || exit /b 1
set /a TRY=0
:wait
ping -n 2 127.0.0.1 >nul
set /a TRY+=1
docker exec %C% mysql -h127.0.0.1 -umusicbox -ptest musicbox_test -e "select 1" >nul 2>nul && goto ready
if %TRY% lss 60 goto wait
echo MySQL tam khong khoi dong duoc.
docker stop %C% >nul
exit /b 1
:ready
"%JDK17%\bin\java" -Dfile.encoding=UTF-8 -cp "tests\out;host-application\out;host-application\lib\*" DbTest tests\db-test.properties
set R=%ERRORLEVEL%
if %R%==0 "%JDK17%\bin\java" -Dfile.encoding=UTF-8 -Dport=9131 -cp "tests\out;host-application\out;host-application\lib\*" SimCards smart_card_music_box\bin\smart_card\javacard\smart_card.cap 3 9131 ShopTest tests\db-test.properties
if %R%==0 set R=%ERRORLEVEL%
docker stop %C% >nul
exit /b %R%
