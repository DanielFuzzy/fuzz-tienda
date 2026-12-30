-- Where the stick strikes one cymbal, when the owner has moved it. Without a row, the usual point of its type counts.
create table sounds.strike_point (
    -- Refers to collection.cymbal_asset. Contexts do not share constraints.
    cymbal_id   uuid             not null,
    category_id uuid             not null references sounds.category,
    x           double precision not null check (x between 0 and 1),
    y           double precision not null check (y between 0 and 1),
    primary key (cymbal_id, category_id)
);

-- All sounds of a hi-hat had the same point. What the owner has changed stays.
update sounds.category_use as used
set x = apart.x, y = apart.y
from (values
    ('5c000000-0000-4000-8000-000000000001'::uuid, 0.62, 0.82),
    ('5c000000-0000-4000-8000-000000000002'::uuid, 0.80, 0.66),
    ('5c000000-0000-4000-8000-000000000003'::uuid, 0.87, 0.46)
) as apart (category_id, x, y)
where used.cymbal_type = 'HI_HAT' and used.category_id = apart.category_id
    and used.x = 0.78 and used.y = 0.69;

-- Recordings that the app cut before are cut again, closer to the cymbal. This only adds a version: visitors
-- hear the approved one until the owner approves the new one.
create temporary table cut_again as
select recording.id as recording_id, latest.number
from sounds.recording
join lateral (
    select * from sounds.take where take.recording_id = recording.id order by number desc limit 1
) as latest on true
where recording.status in ('APPROVED', 'NEEDS_REVIEW')
    and latest.wanted_from is null and latest.wanted_to is null and latest.from_second is not null;

insert into sounds.take (id, recording_id, number, created_at)
select gen_random_uuid(), recording_id, number + 1, now() from cut_again;

update sounds.recording set status = 'QUEUED', version = version + 1
where id in (select recording_id from cut_again);

-- Later, so that the version of the app that is about to stop doesn't do it in the old way.
insert into messaging.outbox (id, topic, subject_id, created_at, available_at)
select gen_random_uuid(), 'sounds.prepare', recording_id, now(), now() + interval '5 minutes' from cut_again;

drop table cut_again;
