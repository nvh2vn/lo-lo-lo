@echo off
rem Lam lai demo voi the moi: dong cua so sim.bat roi chay lai. App tu cap ma the tiep theo nen khong trung ma cu.
rem Script nay chi xoa du lieu luu bang FILE (khi chay app khong co db.properties); database khong bi dung toi.
echo Se xoa thu muc host-application\data (khoa tin cay luu bang file). Bam Ctrl+C de huy.
pause
if exist "%~dp0..\host-application\data" rmdir /s /q "%~dp0..\host-application\data"
echo Xong. Muon co the trong moi: dong cua so sim.bat va chay lai scripts\sim.bat
