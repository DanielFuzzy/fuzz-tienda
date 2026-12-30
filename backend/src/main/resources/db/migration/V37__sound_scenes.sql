-- What a photo says about how it was taken. Measured from its pixels, and only for single cymbals.
create table studio.sight (
    photo_id    uuid primary key references studio.photo on delete cascade,
    -- Short axis of the rim compared to the long one: 1 is seen straight on.
    roundness   double precision not null,
    -- Where the cymbal faces in the photo, in degrees: 90 is up, 0 is right.
    towards     double precision not null,
    -- Where the mounting hole is, in diameters from the middle of the rim.
    hole_x      double precision not null,
    hole_y      double precision not null,
    hole_found  boolean          not null,
    light       varchar(10)      not null,
    warmth      varchar(10)      not null,
    measured_at timestamptz      not null
);

alter table studio.shot
    add column mask_checksum varchar(64),
    add column roundness     double precision,
    add column towards       double precision,
    add column off_x         double precision,
    add column off_y         double precision,
    add column hole_found    boolean,
    add column light         varchar(10),
    add column warmth        varchar(10),
    -- Shares of the picture.
    add column hole_x        double precision,
    add column hole_y        double precision,
    add column rim_x         double precision,
    add column rim_y         double precision,
    add column rim_diameter  double precision,
    add column room_turned   boolean,
    add column stand_version integer;

-- Existing photoshoots can get the new picture too, once the owner asks for it.
insert into studio.shot (id, shoot_id, cymbal_id, role, number, status, created_at)
select gen_random_uuid(), id, cymbal_id, 'PLAYING', 1, 'NOT_AVAILABLE', now() from studio.shoot;

-- Retired rooms stay for the pictures that were made in them.
alter table studio.scene add column retired boolean not null default false;
update studio.scene set retired = true where id = '5ce00000-0000-4000-8000-000000000001';

-- The files are part of the application: studio/room-*.jpg, drawn by tools/rooms
insert into studio.scene (id, style, origin, checksum, created_at)
values ('5ce00000-0000-4000-8000-000000000002', 'DARK_PREMIUM', 'BUILT_IN',
        'd2e0fc6d10c3fdedccb058f87b47e73a1b31535e99752a6d508c674b66559b3a', '2026-12-30T00:00:00Z'),
       ('5ce00000-0000-4000-8000-000000000003', 'VINTAGE_STUDIO', 'BUILT_IN',
        '48001569135326f5183ac3d331cf46bec28ac52844eab4e79030ee81403ae7ba', '2026-12-30T00:00:00Z'),
       ('5ce00000-0000-4000-8000-000000000004', 'CLEAN_STUDIO', 'BUILT_IN',
        'a52bc3888b1ddcb4115985a25780be689839df94006e62931d4ffe7e734fff24', '2026-12-30T00:00:00Z');

-- Photos that were accepted before are measured once.
insert into messaging.outbox (id, topic, subject_id, created_at, available_at)
select gen_random_uuid(), 'studio.sight', id, now(), now() + interval '5 minutes'
from studio.photo
where profile = 'SINGLE_CYMBAL' and view in ('FRONT', 'ISOMETRIC')
  and status in ('ACCEPTED', 'COMPOSED', 'READY');
