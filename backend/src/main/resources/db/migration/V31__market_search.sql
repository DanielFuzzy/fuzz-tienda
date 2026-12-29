-- Prices are entered by the owner, or found by a search on the web, also for similar models.
alter table pricing.comparable add column origin varchar(20) not null default 'ENTERED';

-- A search of the second-hand market of one country for a model.
create table pricing.market_search (
    id           uuid primary key,
    -- The cymbal it was started for. Refers to collection.cymbal_asset.
    cymbal_id    uuid        not null,
    model_id     uuid        not null,
    market       varchar(20) not null,
    -- Whether the owner asked for it.
    asked        boolean     not null,
    requested_at timestamptz not null,
    finished_at  timestamptz,
    failed       boolean     not null default false,
    found        int         not null default 0
);
create index market_search_model_ix on pricing.market_search (model_id, market, requested_at desc);
-- Several cymbals of a model need one search.
create unique index market_search_open_uq on pricing.market_search (model_id, market)
    where finished_at is null;
