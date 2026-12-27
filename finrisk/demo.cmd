@echo off
setlocal
cd /d "%~dp0"
if exist "E:\IDEAintellij\jdk\jdk-17.0.12\bin\java.exe" set "JAVA_HOME=E:\IDEAintellij\jdk\jdk-17.0.12"
set "MVN=mvn.cmd"
for /d %%G in ("E:\IDEAintellij\IntelliJ IDEA *") do if exist "%%~fG\plugins\maven\lib\maven3\bin\mvn.cmd" set "MVN=%%~fG\plugins\maven\lib\maven3\bin\mvn.cmd"
if "%1"=="redis-test" goto test
set "CACHE_MODE=memory"
call "%MVN%" -o -B spring-boot:run "-Dspring-boot.run.profiles=demo" "-Dspring-boot.run.arguments=--open-browser=true"
goto end
:test
set "CACHE_MODE=redis"
set "LOCAL_MODEL_URL=http://127.0.0.1:19099/v1/chat/completions"
set "LOCAL_MODEL_KEY="
set "AI_TOOLS=true"
call "%MVN%" -o -B spring-boot:test-run "-Dspring-boot.run.main-class=cn.fin.SpringSmoke"
:end
exit /b %errorlevel%
