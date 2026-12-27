create schema gifts;

-- Something small that visitors can find in the display cases. Campaigns are paused, never deleted.
create table gifts.campaign (
    id             uuid primary key,
    name           varchar(80)      not null,
    description    varchar(500),
    -- Only for the owner.
    note           varchar(1000),
    figure         varchar(20)      not null,
    -- The owner's own picture, in S3. Only used with the figure OWN.
    picture_id     uuid,
    total_quantity integer          not null check (total_quantity between 1 and 100000),
    starts_at      timestamptz      not null,
    ends_at        timestamptz      not null,
    hold_hours     integer          not null check (hold_hours between 1 and 720),
    -- Only what the owner decided. Whether it is scheduled, over or used up follows from the rest.
    state          varchar(20)      not null check (state in ('DRAFT', 'ACTIVE', 'PAUSED')),
    -- In the public display cases. It has nothing to do with where the owner keeps anything.
    display_case   integer          not null check (display_case between 1 and 2),
    display_column integer          not null check (display_column between 1 and 8),
    x              double precision not null check (x between 0 and 1),
    size           double precision not null check (size between 0.5 and 2),
    angle          double precision not null check (angle between -180 and 180),
    created_at     timestamptz      not null,
    updated_at     timestamptz      not null,
    version        bigint           not null,
    check (ends_at > starts_at),
    check (state = 'DRAFT' or figure <> 'OWN' or picture_id is not null)
);

-- One piece for one visitor. What is taken is always counted from here. A claim that was held too
-- long keeps the state HELD, and no longer counts.
create table gifts.claim (
    id          uuid primary key,
    campaign_id uuid        not null references gifts.campaign (id),
    code        varchar(20) not null unique,
    -- Fingerprint of a random cookie. It says nothing about the person.
    visitor     varchar(64) not null,
    state       varchar(20) not null check (state in ('HELD', 'CONFIRMED', 'DELIVERED', 'RELEASED')),
    found_at    timestamptz not null,
    held_at     timestamptz not null,
    held_until  timestamptz not null,
    changed_at  timestamptz not null,
    unique (campaign_id, visitor)
);
