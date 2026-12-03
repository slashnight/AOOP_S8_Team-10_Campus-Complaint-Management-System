$root = Split-Path -Parent $MyInvocation.MyCommand.Path
$envFile = Join-Path $root ".env"

if (Test-Path $envFile) {
    Write-Host "Loading environment variables from .env ..." -ForegroundColor Yellow
    Get-Content $envFile | ForEach-Object {
        $line = $_.Trim()
        if ($line -and -not $line.StartsWith("#") -and $line.Contains("=")) {
            $idx = $line.IndexOf("=")
            $key = $line.Substring(0, $idx).Trim()
            $val = $line.Substring($idx + 1).Trim()
            [System.Environment]::SetEnvironmentVariable($key, $val, "Process")
        }
    }
}

$backendPort = if ($env:SERVER_PORT) { $env:SERVER_PORT } else { "8080" }
$frontendPort = if ($env:VITE_PORT) { $env:VITE_PORT } else { "5173" }

Write-Host "Starting Java Spring Boot Backend on http://localhost:$backendPort ..." -ForegroundColor Cyan
Start-Process powershell -ArgumentList "-NoExit", "-Command", "Set-Location '$root\backend'; .\mvnw.cmd spring-boot:run"

Start-Sleep -Seconds 6
Write-Host "Starting React Frontend on http://localhost:$frontendPort ..." -ForegroundColor Green
Start-Process powershell -ArgumentList "-NoExit", "-Command", "Set-Location '$root\frontend-react'; npm run dev"

Start-Sleep -Seconds 3
Start-Process "http://localhost:$frontendPort"
