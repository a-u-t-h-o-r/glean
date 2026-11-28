-- A115：清掉永远无法执行的「validated 且 error_count>0」批次（级联删 public_import_row）。
-- 保留口径（docs/backend-todos-024-impl-001.md §2）：
--   applied / rolled_back 永久保留（审计）
--   validated 且 error_count=0 保留（等人执行）
--   validated 且 error_count>0 删除（修 CSV 后重新预检会生成新批次）
-- 幂等：重复执行只会删 0 行。
DELETE FROM public_import_batch
 WHERE status = 'validated'
   AND error_count > 0;
