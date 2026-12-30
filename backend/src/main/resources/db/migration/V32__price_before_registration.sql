-- What is known about a cymbal that gets its price before it is registered. Its suggestions and the
-- owner's decision are kept like those of a cymbal, under the id of the draft, and go to the cymbal
-- with the registration.
create table pricing.draft (
    -- Refers to aiingestion.ingestion_session. Contexts do not share constraints.
    id           uuid primary key,
    -- The names and the size in lower case. The catalog may not know the model yet.
    model_key    varchar(400) not null,
    described    jsonb        not null,
    described_at timestamptz  not null
);
create index draft_model_ix on pricing.draft (model_key);

-- A model is searched for by its name, because a draft has none in the catalog. This reads the
-- catalog once, to keep what was found so far.
alter table pricing.market_search
    add column model_key varchar(400),
    add column model jsonb;
update pricing.market_search s
set model_key = lower(f.name || '|' || m.product_line || '|' || m.name || '|'
        || trim_scale(m.diameter_inches)),
    model = jsonb_build_object('manufacturer', f.name, 'productLine', m.product_line,
        'name', m.name, 'type', m.type, 'diameterInches', m.diameter_inches)
from collection.cymbal_model m join collection.manufacturer f on f.id = m.manufacturer_id
where m.id = s.model_id;
delete from pricing.market_search where model_key is null;
drop index pricing.market_search_model_ix;
drop index pricing.market_search_open_uq;
alter table pricing.market_search
    alter column model_key set not null,
    alter column model set not null,
    drop column model_id;
create index market_search_model_ix on pricing.market_search (model_key, market, requested_at desc);
-- Several cymbals of a model need one search.
create unique index market_search_open_uq on pricing.market_search (model_key, market)
    where finished_at is null;

-- What a search found belongs to the model, not to the cymbal it was started for.
alter table pricing.comparable
    add column model_key varchar(400),
    -- The offered cymbal in the words of the page, and the place. Null when the page doesn't tell.
    add column offered varchar(300),
    add column place varchar(200);
update pricing.comparable c
set model_key = lower(f.name || '|' || m.product_line || '|' || m.name || '|'
        || trim_scale(m.diameter_inches))
from collection.cymbal_asset a
    join collection.cymbal_model m on m.id = a.model_id
    join collection.manufacturer f on f.id = m.manufacturer_id
where a.id = c.cymbal_id and c.origin <> 'ENTERED';
delete from pricing.comparable where origin <> 'ENTERED' and model_key is null;
create index comparable_model_ix on pricing.comparable (model_key) where removed_at is null;
