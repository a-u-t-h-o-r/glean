# A115：清理「validated 且 error_count>0」的导入批次（级联删行），并打印前后计数。
# 用法：powershell -ExecutionPolicy Bypass -File demo\scripts\cleanup-import-batches.ps1
# 说明：这类批次永远不能执行（apply 会返回 409 GLEAN-2011），留着只会污染管理台列表。
param(
    [string]$Container = "demo-db",
    [string]$DbUser = "glean",
    [string]$DbName = "glean"
)

$ErrorActionPreference = "Stop"
$here = Split-Path -Parent $MyInvocation.MyCommand.Path
$sqlPath = Join-Path $here "cleanup-import-batches.sql"

if (-not (Test-Path $sqlPath)) {
    throw "找不到 $sqlPath"
}

function Invoke-Sql([string]$sql) {
    $out = docker exec $Container psql -U $DbUser -d $DbName -t -A -c $sql 2>&1
    if ($LASTEXITCODE -ne 0) {
        throw ("psql 失败：" + ($out -join "`n"))
    }
    return ($out | Where-Object { $_ -ne "" })
}

$before = Invoke-Sql "SELECT status || '=' || count(*) FROM public_import_batch GROUP BY status ORDER BY status;"
$target = Invoke-Sql "SELECT count(*) FROM public_import_batch WHERE status='validated' AND error_count>0;"

Write-Host ("清理前批次分布：" + (($before | ForEach-Object { $_.Trim() }) -join ", "))
Write-Host ("待清理（validated 且 error_count>0）：" + ($target | Select-Object -First 1))

# 把 SQL 文件拷进容器再执行，避免宿主侧引号转义问题
docker cp $sqlPath "${Container}:/tmp/cleanup-import-batches.sql" | Out-Null
if ($LASTEXITCODE -ne 0) { throw "docker cp 失败" }
$result = docker exec $Container psql -U $DbUser -d $DbName -f /tmp/cleanup-import-batches.sql 2>&1
if ($LASTEXITCODE -ne 0) { throw ("清理失败：" + ($result -join "`n")) }
$result | Where-Object { $_ -match "DELETE" } | ForEach-Object { Write-Host ("清理结果：" + $_.Trim()) }

$after = Invoke-Sql "SELECT status || '=' || count(*) FROM public_import_batch GROUP BY status ORDER BY status;"
$remaining = Invoke-Sql "SELECT count(*) FROM public_import_batch WHERE status='validated' AND error_count>0;"
$rows = Invoke-Sql "SELECT count(*) FROM public_import_row;"

Write-Host ("清理后批次分布：" + (($after | ForEach-Object { $_.Trim() }) -join ", ") + "（无输出=表已空）")
Write-Host ("残留 validated 且 error_count>0：" + ($remaining | Select-Object -First 1))
Write-Host ("public_import_row 总行数：" + ($rows | Select-Object -First 1))
