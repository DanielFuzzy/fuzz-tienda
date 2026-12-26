-- Where a weight comes from. Until now nobody recorded it, so for the weights that are already there
-- it stays empty: they are shown, but never counted as measured.
alter table collection.cymbal_asset add column weight_source varchar(20);
alter table collection.cymbal_asset add constraint cymbal_asset_weight_source_check
    check (weight_source is null
        or (weight_source in ('MEASURED', 'ESTIMATED') and weight_grams is not null));

-- The two flight cases of the owner. Each has eight padded compartments, C1 to C8 from left to right
-- as seen from the front, where the latches are.
create table storage.drawer (
    id             uuid primary key,
    number         smallint not null unique check (number in (1, 2)),
    limit_grams    integer  not null check (limit_grams > 0),
    limit_verified boolean  not null,
    notes          varchar(2000),
    version        bigint   not null
);

-- Empty limits are unknown, not unlimited.
create table storage.compartment (
    id                  uuid primary key,
    drawer_id           uuid     not null references storage.drawer (id),
    number              smallint not null check (number between 1 and 8),
    max_weight_grams    integer check (max_weight_grams > 0),
    max_cymbals         integer check (max_cymbals > 0),
    max_diameter_inches numeric(4, 2) check (max_diameter_inches > 0),
    notes               varchar(2000),
    unique (drawer_id, number)
);

-- 300 kg is what the owner says each case holds, roughly. Nobody has verified it.
insert into storage.drawer (id, number, limit_grams, limit_verified, version)
values ('d0000000-0000-4000-8000-000000000001', 1, 300000, false, 0),
       ('d0000000-0000-4000-8000-000000000002', 2, 300000, false, 0)
on conflict do nothing;
insert into storage.compartment (id, drawer_id, number)
select gen_random_uuid(), d.id, n from storage.drawer d cross join generate_series(1, 8) n
on conflict do nothing;

create function storage.reject_fixed_change() returns trigger
    language plpgsql as
$$
begin
    raise exception '% on % is not allowed', tg_op, tg_table_name;
end;
$$;
create trigger drawer_is_fixed before delete on storage.drawer
    for each row execute function storage.reject_fixed_change();
create trigger compartment_is_fixed before delete on storage.compartment
    for each row execute function storage.reject_fixed_change();

-- A stay is now either in a stack or in a compartment. The rule that a cymbal has one place at a time
-- (placement_current_uk) covers both. The stays in stacks remain exactly as they were: "position"
-- still counts from the bottom and only for stacks, "front_to_back" counts from the front, where a
-- cymbal is taken out first, and only for compartments.
alter table storage.placement alter column stack_id drop not null;
alter table storage.placement add column compartment_id uuid references storage.compartment (id);
alter table storage.placement add column front_to_back integer check (front_to_back >= 0);
alter table storage.placement drop constraint placement_check;
alter table storage.placement add constraint placement_one_place_check
    check (num_nonnulls(stack_id, compartment_id) = 1);
alter table storage.placement add constraint placement_stack_position_check
    check ((ended_at is null and stack_id is not null) = (position is not null));
alter table storage.placement add constraint placement_compartment_index_check
    check ((ended_at is null and compartment_id is not null) = (front_to_back is not null));
create index placement_compartment_ix on storage.placement (compartment_id) where ended_at is null;

-- What the owner confirmed to have done with a cymbal in the drawers.
create table storage.movement (
    id                  uuid primary key,
    sequence            bigint generated always as identity,
    cymbal_id           uuid        not null,
    kind                varchar(20) not null,
    from_stack_id       uuid references storage.stack (id),
    from_compartment_id uuid references storage.compartment (id),
    from_front_to_back  integer,
    to_stack_id         uuid references storage.stack (id),
    to_compartment_id   uuid references storage.compartment (id),
    to_front_to_back    integer,
    reason              varchar(500),
    occurred_at         timestamptz not null
);
create index movement_cymbal_ix on storage.movement (cymbal_id, sequence desc);
create index movement_latest_ix on storage.movement (sequence desc);
create trigger movement_append_only before update or delete on storage.movement
    for each row execute function storage.reject_fixed_change();
