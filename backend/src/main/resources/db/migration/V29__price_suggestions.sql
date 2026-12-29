-- What the owner found on the market. It counts for every cymbal of the same model.
create table pricing.comparable (
    id          uuid primary key,
    -- The cymbal it was entered for. Refers to collection.cymbal_asset.
    cymbal_id   uuid           not null,
    market      varchar(20)    not null,
    kind        varchar(10)    not null,
    title       varchar(300)   not null,
    url         varchar(2000),
    price       numeric(16, 4) not null check (price > 0),
    grade       varchar(20),
    seen_on     date           not null,
    recorded_at timestamptz    not null,
    removed_at  timestamptz
);
create index comparable_cymbal_ix on pricing.comparable (cymbal_id) where removed_at is null;

-- What was suggested, with everything it was based on. Never edited.
create table pricing.suggestion (
    id             uuid primary key,
    cymbal_id      uuid        not null,
    market         varchar(20) not null,
    suggested_at   timestamptz not null,
    method_version int         not null,
    -- Null when there was too little evidence.
    lowest         numeric(16, 4),
    price          numeric(16, 4),
    highest        numeric(16, 4),
    confidence     varchar(10),
    inputs         jsonb       not null,
    evidence       jsonb       not null,
    reasons        jsonb       not null
);
create index suggestion_cymbal_ix on pricing.suggestion (cymbal_id, market, suggested_at desc);

-- What the owner made of a suggestion.
create table pricing.decision (
    suggestion_id uuid primary key references pricing.suggestion (id),
    kind          varchar(10) not null,
    approved      numeric(16, 4) check (approved > 0),
    decided_at    timestamptz not null,
    check ((kind = 'REJECTED') = (approved is null))
);
