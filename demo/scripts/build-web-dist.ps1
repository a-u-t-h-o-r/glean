# 构建前端并投放到 demo/web-dist（供 Nginx 托管，todos-008 A42 / todos-009 A45）
#
# 用法：powershell -ExecutionPolicy Bypass -File demo\scripts\build-web-dist.ps1
# 前置：cd web && npm install 已装过依赖
#
# 说明：只读 web/ 源码、只写 demo/web-dist/，不改 web/ 下任何文件。
# Nginx 把 /usr/share/nginx/html 挂成 ./web-dist，所以本脚本就是「前端上线」的唯一动作。

$ErrorActionPreference = 'Stop'

$scriptDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$demoDir = Split-Path -Parent $scriptDir
$root = Split-Path -Parent $demoDir
$web = Join-Path $root 'web'
$target = Join-Path $demoDir 'web-dist'

Write-Output "[build-web-dist] vite build in $web"
Push-Location $web
try {
    npm run build
    if ($LASTEXITCODE -ne 0) { throw "npm run build failed (exit $LASTEXITCODE)" }
} finally {
    Pop-Location
}

$dist = Join-Path $web 'dist'
if (-not (Test-Path (Join-Path $dist 'index.html'))) { throw "no $dist\index.html after build" }

Write-Output "[build-web-dist] copy $dist -> $target"
if (Test-Path $target) { Remove-Item $target -Recurse -Force }
New-Item -ItemType Directory -Path $target -Force | Out-Null
Copy-Item (Join-Path $dist '*') $target -Recurse -Force

$count = (Get-ChildItem $target -Recurse -File | Measure-Object).Count
Write-Output "[build-web-dist] OK files=$count"

# 防漂移自检：拷完立刻比对 index.html 与主 bundle 名字
$srcHtml = Get-Content (Join-Path $dist 'index.html') -Raw
$dstHtml = Get-Content (Join-Path $target 'index.html') -Raw
if ($srcHtml -ne $dstHtml) { throw "web-dist/index.html 与 web/dist/index.html 不一致（拷贝失败）" }
Write-Output "[build-web-dist] drift check OK"

Write-Output "[build-web-dist] 下一步：cd demo; docker compose --profile full up -d nginx"