@echo off
echo Building Net Central and Debian installer
call mvn -Pdeb clean verify
cd build_results
echo Gathering results
call gather.bat
cd ..
echo Done

