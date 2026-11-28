# 每日备份（Windows 版）：与 backup-db.sh 等价，供 Windows 宿主直接跑或挂到任务计划程序。
#
# 手动：
#   powershell -ExecutionPolicy Bypass -File demo\scripts\backup-db.ps1
# 每天 03:15（任务计划程序）：
#   schtasks /Create /TN "Glean DB Backup" /SC DAILY /ST 03:15 /TR "powershell -ExecutionPolicy Bypass -File D:\javaspace\Agent\Glean\demo\scripts\backup-db.ps1"
#
# 保留最近 7 份 dump；0 字节或 <1KB 的视为失败并删除。

$ErrorActionPreference = 'Stop'

$Container = if ($env:GLEAN_DB_CONTAINER) { $env:GLEAN_DB_CONTAINER } else { 'demo-db' }
$DbUser = if ($env:DB_USER) { $env:DB_USER } else { 'glean' }
$DbName = if ($env:DB_NAME) { $env:DB_NAME } else { 'glean' }
$Keep = 7
$OutDir = Join-Path (Split-Path -Parent $MyInvocation.MyCommand.Path) '..\backup'

$running = docker ps --format '{{.Names}}'
$found = $false
foreach ($n in ($running -split "`n")) {
    if ($n.Trim() -eq $Container) { $found = $true }
}
if (-not $found) {
    Write-Error "container $Container not running"
    exit 1
}

New-Item -ItemType Directory -Path $OutDir -Force | Out-Null
$stamp = Get-Date -Format 'yyyyMMdd-HHmmss'
$file = Join-Path $OutDir "glean-$stamp.dump"

# pg_dump -Fc 走 stdout；PowerShell 的重定向会把二进制弄坏，用 cmd 的 > 落盘
$dumpCmd = "docker exec -i $Container pg_dump -U $DbUser -d $DbName -Fc > `"$file`""
cmd /c $dumpCmd
if ($LASTEXITCODE -ne 0) {
    Write-Error "pg_dump failed (exit $LASTEXITCODE)"
    exit 1
}

$size = (Get-Item $file).Length
if ($size -lt 1024) {
    Remove-Item $file -Force
    Write-Error "dump too small ($size bytes), removed"
    exit 1
}
Write-Output "[$(Get-Date -Format 'yyyy-MM-dd HH:mm:ss')] OK $(Split-Path $file -Leaf) ($size bytes)"

# 只留最近 $Keep 份
Get-ChildItem $OutDir -Filter 'glean-*.dump' |
    Sort-Object LastWriteTime -Descending |
    Select-Object -Skip $Keep |
    ForEach-Object {
        Remove-Item $_.FullName -Force
        Write-Output "[$(Get-Date -Format 'yyyy-MM-dd HH:mm:ss')] pruned $($_.Name)"
    }

# 恢复示例：
#   cmd /c "docker exec -i demo-db pg_restore -U glean -d glean --clean --if-exists < backup\glean-YYYYmmdd-HHMMSS.dump"
