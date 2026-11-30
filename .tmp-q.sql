\pset pager off
select id, status, left(final_answer, 40) as final_answer, jsonb_array_length(gate_report) as rules,
       (select string_agg(g->>'rule' || '=' || (g->>'result'), ' | ') from jsonb_array_elements(gate_report) g where (g->>'result')='fail') as fails
  from sediment where id in (191,194,196) order by id;
select id, page_id, solve_state, left(coalesce(short_answer,'<NULL>'),40) as short_answer from question where id in (2562,2565,2623) order by id;