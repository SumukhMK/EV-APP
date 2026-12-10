@echo off
rem Starts the whole stack in Docker (Postgres, API, web app) and waits until
rem every service is healthy.
rem
rem   start-windows.bat          build and start, then print the address
rem   start-windows.bat stop     stop everything (the database keeps its data)
rem   start-windows.bat logs     follow the API and web logs
rem
rem Needs Docker Desktop. Runs `docker compose --profile full` from backend\.
setlocal

cd /d "%~dp0backend" || exit /b 1

set "ACTION=%~1"
if "%ACTION%"=="" set "ACTION=start"

if /i "%ACTION%"=="stop" (
  docker compose --profile full down
  exit /b %ERRORLEVEL%
)
if /i "%ACTION%"=="logs" (
  docker compose --profile full logs -f api web
  exit /b %ERRORLEVEL%
)
if /i not "%ACTION%"=="start" (
  echo Usage: %~nx0 [start^|stop^|logs]
  exit /b 2
)

docker info >nul 2>&1
if errorlevel 1 (
  echo Docker is not running. Start Docker Desktop, wait for it to say it is running, then run this again.
  exit /b 1
)

for %%P in (5173 8080 5433) do (
  netstat -ano | findstr /r /c:":%%P .*LISTENING" >nul 2>&1 && (
    docker compose --profile full ps --format "{{.Ports}}" 2>nul | findstr ":%%P->" >nul 2>&1 || (
      echo Port %%P is already in use by another program. Stop it ^(an earlier npm run dev or mvnw spring-boot:run?^) and run this again.
      exit /b 1
    )
  )
)

echo Building and starting Postgres, API and web app. The first build takes a few minutes...
docker compose --profile full up -d --build --wait --wait-timeout 600
if errorlevel 1 (
  echo.
  echo The stack did not come up healthy. See: %~nx0 logs
  exit /b 1
)

echo.
echo FleeTech is up.
echo   App:      http://localhost:5173
echo   API:      http://localhost:8080/api/v1
echo   Sign in:  priya@g1mobility.in / demo-build   (local seed account)
echo.
echo   Logs:     %~nx0 logs
echo   Stop:     %~nx0 stop
endlocal
