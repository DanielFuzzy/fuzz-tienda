create schema sales;

-- One attempt to sell one cymbal. What was sold or withdrawn stays as history.
create table sales.listing (
    id           uuid primary key,
    -- Refers to collection.cymbal_asset. Contexts do not share constraints.
    cymbal_id    uuid         not null,
    marketplace  varchar(20)  not null,
    provider     varchar(20)  not null,
    status       varchar(20)  not null,
    title        varchar(99)  not null,
    description  varchar(5000),
    price        numeric(14, 4) check (price > 0),
    currency     varchar(3),
    category     varchar(120),
    condition    varchar(20),
    location     varchar(200),
    url          varchar(2000),
    created_at   timestamptz  not null,
    updated_at   timestamptz  not null,
    exported_at  timestamptz,
    published_at timestamptz,
    version      bigint       not null,
    check ((price is null) = (currency is null)),
    check (status = 'DRAFT' or status = 'REMOVED'
        or (price is not null and category is not null and condition is not null))
);
-- The same cymbal is never for sale twice at a time.
create unique index listing_active_uk on sales.listing (cymbal_id, marketplace)
    where status not in ('SOLD', 'REMOVED');

create table sales.listing_photo (
    listing_id uuid    not null references sales.listing (id) on delete cascade,
    position   integer not null,
    -- Refers to media.asset.
    media_id   uuid    not null,
    primary key (listing_id, position)
);

-- What happened to a listing and when. Rows are only added.
create table sales.listing_change (
    number     bigint generated always as identity primary key,
    listing_id uuid        not null references sales.listing (id) on delete cascade,
    status     varchar(20) not null,
    note       varchar(500),
    at         timestamptz not null
);
create index listing_change_ix on sales.listing_change (listing_id);

-- How the owner sells: one row.
create table sales.setup (
    only_row     boolean primary key default true check (only_row),
    location     varchar(200),
    category     varchar(120),
    photo_folder varchar(500),
    separator    varchar(1)
);

-- The columns of ZapLister's own template, in its order. A null field stays empty in the file.
create table sales.template_column (
    position integer primary key,
    name     varchar(200) not null,
    field    varchar(20)
);
