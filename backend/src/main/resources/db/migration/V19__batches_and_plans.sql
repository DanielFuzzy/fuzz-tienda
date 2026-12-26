-- Photos of several cymbals arrive together and are sorted afterwards. The intake stays the one a file
-- arrived in, because its address in the bucket contains it. "waits_in" is where it belongs now.
alter table media.asset add column sorted_into uuid;
alter table media.asset add column waits_in uuid
    generated always as (coalesce(sorted_into, intake_id)) stored;
drop index media.asset_intake_ix;
create index asset_waits_ix on media.asset (waits_in) where removed_at is null;

create table aiingestion.batch (
    id         uuid primary key,
    status     varchar(20) not null,
    language   varchar(20) not null,
    failure    varchar(500),
    grouped_by varchar(100),
    created_at timestamptz not null,
    version    bigint      not null
);

-- Which photos show the same cymbal, as suggested and as corrected by the owner. A confirmed group
-- becomes a draft with the same id.
create table aiingestion.photo_group (
    id         uuid primary key,
    batch_id   uuid        not null references aiingestion.batch (id),
    position   integer     not null,
    photos     uuid[]      not null,
    -- Null for groups the owner made.
    confidence varchar(10),
    evidence   varchar(500)
);
create index photo_group_batch_ix on aiingestion.photo_group (batch_id);

create table aiingestion.batch_draft (
    draft_id    uuid primary key references aiingestion.session (id),
    batch_id    uuid    not null references aiingestion.batch (id),
    position    integer not null,
    -- What the owner has checked, ready to be registered. The hash tells whether the form has changed
    -- since.
    sheet       text,
    form_hash   varchar(32),
    check ((sheet is null) = (form_hash is null))
);
create index batch_draft_batch_ix on aiingestion.batch_draft (batch_id);

-- Where the cymbals of a batch should stand. Only a proposal: storage.placement knows nothing of it.
create table storage.placement_plan (
    id         uuid primary key,
    status     varchar(30) not null,
    complete   boolean     not null,
    -- Identifies the drawers and cymbals the places were calculated for.
    made_for   varchar(64) not null,
    created_at timestamptz not null,
    version    bigint      not null
);
create table storage.planned_cymbal (
    plan_id         uuid          not null references storage.placement_plan (id),
    -- Names the cymbal before it is registered. It is the id of its draft.
    key             uuid          not null,
    position        integer       not null,
    cymbal_id       uuid,
    name            varchar(500)  not null,
    type            varchar(30)   not null,
    diameter_inches numeric(5, 2) not null,
    weight_grams    integer,
    measured        boolean       not null,
    drawer_id       uuid references storage.drawer (id),
    compartment     smallint check (compartment between 1 and 8),
    -- The cymbals that belong in front of it. An index would change with every one put away before.
    in_front        uuid[]        not null,
    chosen_by_owner boolean       not null,
    placed_at       timestamptz,
    primary key (plan_id, key),
    check ((drawer_id is null) = (compartment is null)),
    check (placed_at is null or cymbal_id is not null)
);
create index planned_cymbal_waiting_ix on storage.planned_cymbal (cymbal_id) where placed_at is null;
