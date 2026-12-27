@echo off
setlocal
set "REDIS_HOME=D:\Tools\Redis-8.0.3-Windows-x64-msys2"
if not defined REDIS_PORT set "REDIS_PORT=6379"
rem Reuse the local service. Never stop it or launch a second instance on the same port.
powershell.exe -NoProfile -NonInteractive -Command "$port=0; if(![int]::TryParse($env:REDIS_PORT,[ref]$port) -or $port -lt 1 -or $port -gt 65535){exit 2}; $tcp=New-Object Net.Sockets.TcpClient; try{$tcp.Connect('127.0.0.1',$port)}catch{exit 1}; try{$s=$tcp.GetStream();$s.ReadTimeout=2000;$b=[Text.Encoding]::ASCII.GetBytes('INFO server'+[Environment]::NewLine+'QUIT'+[Environment]::NewLine);$s.Write($b,0,$b.Length);$r=New-Object IO.StreamReader($s);$reply=$r.ReadToEnd();if($reply -match '(?m)^redis_version:([0-9.]+)'){Write-Host ('Running Redis '+$Matches[1]+' on port '+$port);if([version]$Matches[1] -ge [version]'8.0'){exit 0}};exit 2}catch{exit 2}finally{$tcp.Close()}"
if errorlevel 2 (
  echo Check REDIS_PORT, Redis authentication and server version. No service was changed.
  exit /b 2
)
if not errorlevel 1 exit /b 0
if not exist "%REDIS_HOME%\redis-server.exe" exit /b 3
if not exist "%REDIS_HOME%\redis.local.conf" exit /b 3
cd /d "%REDIS_HOME%" || exit /b 3
"%REDIS_HOME%\redis-server.exe" redis.local.conf --bind 127.0.0.1 --protected-mode yes --port %REDIS_PORT%
exit /b %errorlevel%
