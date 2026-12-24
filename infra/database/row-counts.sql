-- Rows of every table except sessions, to compare a restored database with the original.
select schemaname || '.' || relname,
       (xpath('/row/n/text()', query_to_xml(
           format('select count(*) as n from %I.%I', schemaname, relname), false, true, '')))[1]
from pg_stat_user_tables
where schemaname <> 'access'
order by 1;
