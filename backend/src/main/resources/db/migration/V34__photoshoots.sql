-- Empty rooms that cymbals are put into. The file of a scene never changes and never shows a cymbal.
create table studio.scene (
    id             uuid primary key,
    style          varchar(20)  not null,
    origin         varchar(20)  not null,
    -- What painted it. Null for those that come with the application or from the owner.
    provider       varchar(40),
    model          varchar(100),
    generation_id  varchar(200),
    prompt_version integer,
    prompt         text,
    checksum       varchar(64)  not null,
    created_at     timestamptz  not null,
    created_by     varchar(100),
    check ((origin = 'GENERATED') = (prompt is not null))
);

-- The file is part of the application: studio/scene-dark-premium.jpg
insert into studio.scene (id, style, origin, checksum, created_at)
values ('5ce00000-0000-4000-8000-000000000001', 'DARK_PREMIUM', 'BUILT_IN',
        '88f93c694382aef7cd8d36ecc7da09ff80e8a8094c72b37f3b01226c483b0fc8', '2026-12-30T00:00:00Z');

-- Pictures of one physical cymbal in one room.
create table studio.shoot (
    id          uuid primary key,
    -- Refers to collection.cymbal_asset. Contexts do not share constraints.
    cymbal_id   uuid         not null,
    style       varchar(20)  not null,
    -- Not a foreign key: the id is chosen before the room is painted.
    scene_id    uuid,
    stand       varchar(20)  not null,
    status      varchar(20)  not null,
    failure     varchar(500),
    created_at  timestamptz  not null,
    created_by  varchar(100) not null,
    approved_at timestamptz,
    approved_by varchar(100),
    version     bigint       not null,
    check (status in ('DRAFT', 'CANCELLED') or scene_id is not null)
);
create index shoot_cymbal_ix on studio.shoot (cymbal_id, created_at);

-- Every version of every picture. Making one again adds a row and changes no other.
create table studio.shot (
    id              uuid primary key,
    shoot_id        uuid         not null references studio.shoot,
    cymbal_id       uuid         not null,
    role            varchar(20)  not null,
    number          integer      not null,
    -- What it shows. The mask and the photo itself are found through it.
    photo_id        uuid references studio.photo,
    status          varchar(20)  not null,
    failure         varchar(500),
    created_at      timestamptz  not null,
    decided_at      timestamptz,
    decided_by      varchar(100),
    published       boolean      not null default false,
    -- What came out. The files are in S3 beside the photo.
    width           integer,
    height          integer,
    bytes           bigint,
    checksum        varchar(64),
    source_checksum varchar(64),
    stand           varchar(20),
    -- Where the whole cymbal is, as shares of the picture. Null for close-ups.
    box_x           double precision,
    box_y           double precision,
    box_width       double precision,
    box_height      double precision,
    process         integer,
    unique (shoot_id, role, number),
    check ((status = 'NOT_AVAILABLE') = (photo_id is null)),
    check (not published or checksum is not null),
    check (status not in ('REVIEW', 'APPROVED', 'SUPERSEDED') or checksum is not null)
);
-- Visitors never see two pictures for the same purpose.
create unique index shot_published_uk on studio.shot (cymbal_id, role) where published;
