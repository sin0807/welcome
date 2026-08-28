# 单 jar 部署的合包脚本：构建前端并复制进后端静态资源目录
# 用法：在仓库根目录执行  powershell -ExecutionPolicy Bypass -File scripts\build-bundle.ps1
$ErrorActionPreference = "Stop"

$root = Split-Path -Parent $PSScriptRoot
Set-Location (Join-Path $root "frontend")

Write-Host "== 1/2 构建前端 =="
npm.cmd run build
if ($LASTEXITCODE -ne 0) { throw "前端构建失败" }

Write-Host "== 2/2 复制到 backend/src/main/resources/static =="
$static = Join-Path $root "backend\src\main\resources\static"
if (Test-Path $static) { Remove-Item -LiteralPath $static -Recurse -Force }
New-Item -ItemType Directory -Force -Path $static | Out-Null
Copy-Item -Path (Join-Path $root "frontend\dist\*") -Destination $static -Recurse -Force

Write-Host "完成。接下来：cd backend && mvn -DskipTests package 产出含前端的单 jar。"
