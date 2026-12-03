# 查库核对一次评测跑批的闸门与短答结果（评测脚本读不到闸门，只能查库）
#
# 用法：
#   pwsh -File tools\eval\check-gate.ps1 -Run data\eval\runs\run-2026-12-03T05-03-07.jsonl
#
# 为什么需要它：`GET /api/questions/{id}` 的响应里**没有** `gateReport` 字段
# （实测字段：id/pageId/orderIndex/subject/stemMd/stemBlocks/solveState/errorMessage/createSource/
# mergedFrom/latestSessionId/sedimentId/createdAt/shortAnswer），闸门明细挂在 `sediment` 上。
# 所以「闸门 0 误伤」只能在 sediment 落库后查库确认，脚本回执的 gateFails 恒为空。

param(
    [Parameter(Mandatory = $true)][string]$Run
)

$ErrorActionPreference = 'Stop'
$root = (Resolve-Path "$PSScriptRoot\..\..").Path
$runPath = if ([IO.Path]::IsPathRooted($Run)) { $Run } else { Join-Path $root $Run }
if (-not (Test-Path $runPath)) { throw "找不到跑批文件：$runPath" }

$rows = Get-Content $runPath -Encoding UTF8 | Where-Object { $_.Trim() } | ForEach-Object { $_ | ConvertFrom-Json }
$ids = ($rows | Where-Object { $_.questionId } | ForEach-Object { $_.questionId }) -join ','
if (-not $ids) { throw "跑批文件里没有 questionId" }

Write-Host "跑批：$(Split-Path $runPath -Leaf)（$($rows.Count) 条，$((($ids -split ',').Count)) 个题目 id）" -ForegroundColor Cyan

function Invoke-Sql([string]$sql) {
    docker exec demo-db psql -U glean -d glean -c $sql 2>&1
}

Write-Host "`n=== 1. 短答与沉淀状态 ===" -ForegroundColor Yellow
Invoke-Sql @"
select count(*) as questions,
       count(*) filter (where short_answer is null) as short_answer_null,
       count(*) filter (where solve_state <> 'done') as not_done
from question where id in ($ids);
"@

Invoke-Sql @"
select s.status, count(*) as n
from sediment s where s.question_id in ($ids) group by 1 order by 2 desc;
"@

Write-Host "`n=== 2. 闸门 fail 汇总（规则 × 次数）===" -ForegroundColor Yellow
Invoke-Sql @"
select r->>'rule' as rule, count(*) as fails
from sediment s, jsonb_array_elements(coalesce(s.gate_report,'[]'::jsonb)) r
where s.question_id in ($ids) and r->>'result' = 'fail'
group by 1 order by 2 desc;
"@

Write-Host "`n=== 3. 逐题明细（只列有 fail 的题）===" -ForegroundColor Yellow
Invoke-Sql @"
select s.question_id,
       s.status,
       coalesce(q.short_answer,'<NULL>') as short_answer,
       string_agg(r->>'rule', ',' order by r->>'rule') as failed_rules
from sediment s
join question q on q.id = s.question_id,
     jsonb_array_elements(coalesce(s.gate_report,'[]'::jsonb)) r
where s.question_id in ($ids) and r->>'result' = 'fail'
group by 1,2,3 order by 1;
"@

Write-Host "`n判读口径：第 1 段 short_answer_null 应为 0；第 2 段应为空表（没有任何规则 fail）。" -ForegroundColor Green
