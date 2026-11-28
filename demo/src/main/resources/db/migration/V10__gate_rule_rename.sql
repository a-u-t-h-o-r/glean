-- V10：闸门规则 optionCheck → answerUniqueness（api-spec v1.20，2026-11-27）
-- 原因：gate_report.rule=optionCheck 与 message.quality.optionCheck（三重自检·选项回代，恒 null）同名不同义。
-- 真库基线：sediment 85 行，其中 4 行（id=114/115/116/117）携带该规则；只改 rule 名，不动 result/reason 与其他列。
UPDATE sediment s
   SET gate_report = (
         SELECT jsonb_agg(
                  CASE WHEN e->>'rule' = 'optionCheck'
                       THEN jsonb_set(e, '{rule}', '"answerUniqueness"'::jsonb, false)
                       ELSE e END
                  ORDER BY ord)
           FROM jsonb_array_elements(s.gate_report) WITH ORDINALITY AS t(e, ord))
 WHERE jsonb_typeof(s.gate_report) = 'array'
   AND EXISTS (SELECT 1 FROM jsonb_array_elements(s.gate_report) e
                WHERE e->>'rule' = 'optionCheck');
-- 期望：UPDATE 4
