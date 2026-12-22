@echo off
setlocal
cd /d "%~dp0"
set "MVN=mvn.cmd"
for /d %%G in ("E:\IDEAintellij\IntelliJ IDEA *") do if exist "%%~fG\plugins\maven\lib\maven3\bin\mvn.cmd" set "MVN=%%~fG\plugins\maven\lib\maven3\bin\mvn.cmd"
if not defined MAVEN_ARGS goto online
call "%MVN%" -o -B spring-boot:run "-Dspring-boot.run.profiles=demo" "-Dspring-boot.run.arguments=--open-browser=true"
goto done
:online
call "%MVN%" -B spring-boot:run "-Dspring-boot.run.profiles=demo" "-Dspring-boot.run.arguments=--open-browser=true"
:done
if errorlevel 1 pause
