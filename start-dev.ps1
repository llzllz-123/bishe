# 一键启动开发环境（后端 8080 + 前端 5173）
$ErrorActionPreference = "Continue"

Write-Host "=== 1. 检查 Ollama 本地向量服务 (bge-m3) ===" -ForegroundColor Cyan
try {
    Invoke-RestMethod http://127.0.0.1:11434/api/tags -TimeoutSec 2 | Out-Null
    Write-Host "Ollama 已在运行 (127.0.0.1:11434)" -ForegroundColor Green
} catch {
    Write-Host "正在后台启动 Ollama serve..." -ForegroundColor Yellow
    Start-Process -FilePath "ollama" -ArgumentList "serve" -WindowStyle Hidden
    Start-Sleep -Seconds 2
}

Write-Host "=== 2. 启动 Spring Boot 3 后端 (端口 8080) ===" -ForegroundColor Cyan
$backendDir = Join-Path $PSScriptRoot "backend"
Start-Process powershell -ArgumentList "-NoExit", "-Command", "cd '$backendDir'; mvn -s settings-aliyun.xml spring-boot:run"

Write-Host "=== 3. 启动 Vue 3 前端 (端口 5173) ===" -ForegroundColor Cyan
$frontendDir = Join-Path $PSScriptRoot "frontend"
Start-Process powershell -ArgumentList "-NoExit", "-Command", "cd '$frontendDir'; cmd /c npm run dev"

Write-Host "启动指令已发送！请稍候 10 秒后访问: http://localhost:5173" -ForegroundColor Green
