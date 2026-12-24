create schema storage;

-- Removed units and stacks stay, because the placement history refers to them.
create table storage.unit (
    id               uuid primary key,
    name             varchar(120) not null,
    kind             varchar(20)  not null,
    max_weight_grams integer check (max_weight_grams > 0),
    notes            varchar(2000),
    version          bigint       not null,
    removed_at       timestamptz
);
create unique index unit_name_uk on storage.unit (lower(name)) where removed_at is null;

create table storage.stack (
    id                  uuid primary key,
    unit_id             uuid         not null references storage.unit (id),
    name                varchar(120) not null,
    sort_order          integer      not null,
    max_cymbals         integer      not null check (max_cymbals > 0),
    max_diameter_inches numeric(4, 2) check (max_diameter_inches > 0),
    allowed_types       text[]       not null,
    notes               varchar(2000),
    removed_at          timestamptz
);
create index stack_unit_ix on storage.stack (unit_id);

-- A row per stay in a stack. The position, from 0 at the bottom, is kept only while it lasts.
create table storage.placement (
    id        uuid primary key,
    -- Refers to collection.cymbal_asset. No foreign key, because contexts do not share constraints.
    cymbal_id uuid        not null,
    stack_id  uuid        not null references storage.stack (id),
    position  integer check (position >= 0),
    placed_at timestamptz not null,
    ended_at  timestamptz,
    check ((ended_at is null) = (position is not null))
);

-- A cymbal lies in one place at a time.
create unique index placement_current_uk on storage.placement (cymbal_id) where ended_at is null;
create index placement_history_ix on storage.placement (cymbal_id, placed_at desc);
create index placement_stack_ix on storage.placement (stack_id) where ended_at is null;
