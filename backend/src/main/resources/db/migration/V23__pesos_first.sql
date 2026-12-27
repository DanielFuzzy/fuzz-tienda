-- Pesos for everything until the owner chooses something else. What was chosen before stays.
with chosen as (
    insert into currency.setting (reporting_currency) values ('MXN')
    on conflict do nothing
    returning reporting_currency
), work as (
    select 'acquisition.convert-total' as topic, id from acquisition.record
    union all
    select 'valuation.convert-estimate', id from valuation.estimate
)
insert into messaging.outbox (id, topic, subject_id, created_at, available_at)
select gen_random_uuid(), work.topic, work.id, now(), now() from work cross join chosen;
