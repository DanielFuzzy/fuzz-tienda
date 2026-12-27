-- Photos of real places that cymbals are put in front of. The file of a background never changes.
create table studio.background (
    id               uuid primary key,
    number           bigint generated always as identity,
    file_id          uuid             not null,
    created_at       timestamptz      not null,
    name             varchar(80)      not null,
    profiles         text[]           not null check (cardinality(profiles) > 0),
    views            text[]           not null,
    -- Centre of the cymbal and diameter of one of the reference size, as shares of the picture.
    x                double precision not null,
    y                double precision not null,
    size             double precision not null,
    -- Null as long as the background has no scale. Every cymbal then has the same size.
    reference_inches numeric(4, 2),
    light            varchar(10)      not null,
    vary_across      double precision not null,
    vary_down        double precision not null,
    vary_scale       double precision not null,
    vary_framing     double precision not null,
    vary_rotation    double precision not null,
    enabled          boolean          not null
);

-- The backgrounds of today stay in use for what they were used for, without a scale and without
-- differences until the owner sets them. The straight one was also used for angled photos when
-- there was no angled one. Older ones are kept only where a picture was made with them.
insert into studio.background
    (id, file_id, created_at, name, profiles, views, x, y, size, light,
     vary_across, vary_down, vary_scale, vary_framing, vary_rotation, enabled)
select l.id, l.file_id, l.created_at,
       case l.part when 'STRAIGHT' then 'Studio, straight on' else 'Studio, at an angle' end
           || case when l.newest then '' else ' (' || to_char(l.created_at, 'YYYY-MM-DD HH24:MI') || ')' end,
       case l.part when 'STRAIGHT' then '{SINGLE_CYMBAL,DETAIL}'::text[] else '{SINGLE_CYMBAL}' end,
       case
           when l.part = 'ANGLED' then '{ISOMETRIC}'::text[]
           when exists (select from studio.look where part = 'ANGLED') then '{FRONT,BACK}'
           else '{FRONT,BACK,ISOMETRIC}'
       end,
       l.x, l.y, l.size, 'LEFT', 0, 0, 0, 0, 0, l.newest
from (select *, number = max(number) over (partition by part) as newest from studio.look) l
where l.part <> 'LOGO'
  and (l.newest or exists (select from studio.photo p where p.background_id = l.id))
order by l.number;

-- Every picture and everything it was made with. Only "finished" ever changes, once.
create table studio.composition (
    id            uuid primary key,
    number        bigint generated always as identity,
    photo_id      uuid             not null references studio.photo,
    background_id uuid             not null references studio.background,
    logo_id       uuid references studio.look,
    x             double precision not null,
    y             double precision not null,
    size          double precision not null,
    rotation      double precision not null,
    crop_left     double precision not null,
    crop_top      double precision not null,
    crop_side     double precision not null,
    light         varchar(10)      not null,
    seed          bigint           not null,
    true_to_size  boolean          not null,
    created_at    timestamptz      not null,
    -- False while the picture is being made, and for good if that failed.
    finished      boolean          not null default false,
    -- Raise the default when the arithmetic changes, so that it is known which pictures would differ.
    process       integer          not null default 1
);
create index composition_photo_ix on studio.composition (photo_id);

insert into studio.composition
    (id, photo_id, background_id, logo_id, x, y, size, rotation, crop_left, crop_top, crop_side,
     light, seed, true_to_size, created_at, finished)
select p.result_id, p.id, p.background_id, p.logo_id, l.x, l.y, l.size, 0, 0, 0, 1, 'LEFT', 0,
       false, p.created_at, p.status <> 'COMPOSING'
from studio.photo p join studio.look l on l.id = p.background_id
where p.result_id is not null;

alter table studio.photo
    add column profile        varchar(30),
    add column rim_diameter   double precision,
    add column subject_width  integer,
    add column subject_height integer,
    add column brightness     double precision,
    add column size_ratio     double precision,
    add column left_out       double precision,
    -- Started by the app and not looked at by the owner yet.
    add column automatic      boolean not null default false,
    -- Moved to the composition. This also drops the rule that needed them.
    drop column background_id,
    drop column logo_id;

update studio.photo
set profile = case when width is not null and rim_in_sight is null then 'DETAIL' else 'SINGLE_CYMBAL' end;

alter table studio.photo
    alter column profile set not null,
    add foreign key (result_id) references studio.composition,
    add check (status not in ('COMPOSING', 'COMPOSED', 'READY')
        or (view is not null and width is not null and result_id is not null));

-- From now on the main photo of a cymbal is cut out without being asked. This also looks at those
-- that are already here. Photos that were worked on before are left alone.
insert into messaging.outbox (id, topic, subject_id, created_at, available_at)
select gen_random_uuid(), 'studio.automatic', id, now(), now()
from collection.cymbal_asset where archived_at is null;
