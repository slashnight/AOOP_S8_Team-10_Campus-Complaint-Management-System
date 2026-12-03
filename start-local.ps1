$root = Split-Path -Parent $MyInvocation.MyCommand.Path
Write-Host "Starting Java Spring Boot Backend on http://localhost:8080 ..." -ForegroundColor Cyan
Start-Process powershell -ArgumentList "-NoExit", "-Command", "Set-Location '$root\backend'; .\mvnw.cmd spring-boot:run"

Start-Sleep -Seconds 6
Write-Host "Starting React Frontend on http://localhost:5173 ..." -ForegroundColor Green
Start-Process powershell -ArgumentList "-NoExit", "-Command", "Set-Location '$root\frontend-react'; npm run dev"

Start-Sleep -Seconds 3
Start-Process "http://localhost:5173"
