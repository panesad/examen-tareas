@echo off
setlocal
cd /d "%~dp0"
start "" "%~dp0runtime\bin\javaw.exe" -jar "%~dp0examen-connect.jar"
