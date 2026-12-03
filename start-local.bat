@echo off
title CampusResolve - Full-Stack Launcher
echo Starting CampusResolve Java Spring Boot Backend (Port 8080)...
start "CampusResolve Backend (Java)" cmd /k "cd /d "%~dp0backend" && mvnw.cmd spring-boot:run"

echo Waiting 6 seconds for backend initialization...
timeout /t 6 /nobreak >nul

echo Starting CampusResolve React Frontend (Port 5173)...
start "CampusResolve Frontend (React)" cmd /k "cd /d "%~dp0frontend-react" && npm run dev"

echo Opening http://localhost:5173 in your browser...
timeout /t 3 /nobreak >nul
start http://localhost:5173
