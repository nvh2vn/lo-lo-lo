@echo off
rem Xoa danh sach khoa tin cay cua demo. Sau do khoi dong lai simulator trong JCIDE (F5) de co the moi.
if exist "%~dp0..\host-application\data" rmdir /s /q "%~dp0..\host-application\data"
echo Da xoa du lieu demo. Hay khoi dong lai simulator trong JCIDE.
