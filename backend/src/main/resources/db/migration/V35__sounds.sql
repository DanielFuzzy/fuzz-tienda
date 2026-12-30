create schema sounds;

-- What can be recorded. The key never changes. The label of a built-in one is translated by the pages.
create table sounds.category (
    id       uuid primary key,
    key      varchar(60)  not null unique,
    label    varchar(80)  not null,
    built_in boolean      not null
);

-- Which of them belong to which type of cymbal. Switching one off keeps its recordings.
create table sounds.category_use (
    cymbal_type varchar(30) not null,
    category_id uuid        not null references sounds.category,
    required    boolean     not null,
    position    integer     not null,
    active      boolean     not null,
    -- Where the stick strikes, as shares of the cymbal. Null when nothing strikes it.
    x           double precision check (x between 0 and 1),
    y           double precision check (y between 0 and 1),
    primary key (cymbal_type, category_id),
    check ((x is null) = (y is null))
);

insert into sounds.category (id, key, label, built_in) values
    ('5c000000-0000-4000-8000-000000000001', 'HIHAT_CLOSED', 'Closed', true),
    ('5c000000-0000-4000-8000-000000000002', 'HIHAT_PARTIALLY_OPEN', 'Partially open', true),
    ('5c000000-0000-4000-8000-000000000003', 'HIHAT_OPEN', 'Open', true),
    ('5c000000-0000-4000-8000-000000000004', 'HIHAT_FOOT_CHICK', 'Foot chick', true),
    ('5c000000-0000-4000-8000-000000000005', 'RIDE_BOW', 'Bow', true),
    ('5c000000-0000-4000-8000-000000000006', 'RIDE_BELL', 'Bell', true),
    ('5c000000-0000-4000-8000-000000000007', 'RIDE_EDGE_CRASH', 'Edge / crash', true),
    ('5c000000-0000-4000-8000-000000000008', 'CRASH_STRIKE', 'Crash', true),
    ('5c000000-0000-4000-8000-000000000009', 'SPLASH_STRIKE', 'Splash', true),
    ('5c000000-0000-4000-8000-000000000010', 'CHINA_STRIKE', 'China', true);

insert into sounds.category_use (cymbal_type, category_id, required, position, active, x, y)
select type, category.id, required, position, true, x, y
from (values
    ('HI_HAT', 'HIHAT_CLOSED', true, 1, 0.78, 0.69),
    ('HI_HAT', 'HIHAT_PARTIALLY_OPEN', true, 2, 0.78, 0.69),
    ('HI_HAT', 'HIHAT_OPEN', true, 3, 0.78, 0.69),
    ('HI_HAT', 'HIHAT_FOOT_CHICK', false, 4, null, null),
    ('RIDE', 'RIDE_BOW', true, 1, 0.66, 0.53),
    ('RIDE', 'RIDE_BELL', true, 2, 0.5, 0.43),
    ('RIDE', 'RIDE_EDGE_CRASH', true, 3, 0.82, 0.7),
    ('CRASH', 'CRASH_STRIKE', true, 1, 0.77, 0.69),
    ('CRASH_RIDE', 'CRASH_STRIKE', true, 1, 0.77, 0.69),
    ('CRASH_RIDE', 'RIDE_BOW', true, 2, 0.66, 0.53),
    ('CRASH_RIDE', 'RIDE_BELL', false, 3, 0.5, 0.43),
    ('SPLASH', 'SPLASH_STRIKE', true, 1, 0.77, 0.69),
    ('CHINA', 'CHINA_STRIKE', true, 1, 0.78, 0.69)
) as seed (type, key, required, position, x, y)
join sounds.category on category.key = seed.key;

-- One recording of one physical cymbal. The uploaded file stays in media.asset and never changes.
create table sounds.recording (
    id              uuid primary key,
    -- Refers to collection.cymbal_asset. Contexts do not share constraints.
    cymbal_id       uuid         not null,
    category_id     uuid         not null references sounds.category,
    -- Refers to media.asset. Unique, so that sending it twice makes no second recording.
    media_id        uuid         not null unique,
    status          varchar(20)  not null,
    failure         varchar(500),
    capture_method  varchar(30)  not null,
    -- What the browser calls the input. It says little about the real microphone.
    device_label    varchar(200),
    -- Only what the owner has said about this recording.
    microphone      varchar(120),
    audio_interface varchar(120),
    notes           varchar(2000),
    -- Measured in the file. Null when it doesn't say.
    codec           varchar(40),
    sample_rate     integer,
    bit_depth       integer,
    channels        integer,
    seconds         double precision,
    created_at      timestamptz  not null,
    created_by      varchar(100) not null,
    decided_at      timestamptz,
    decided_by      varchar(100),
    -- The version that visitors may hear. Another one can be in the making meanwhile.
    approved_take   uuid,
    version         bigint       not null
);
create index recording_cymbal_ix on sounds.recording (cymbal_id);
create unique index recording_approved_uk on sounds.recording (cymbal_id, category_id)
    where approved_take is not null;

-- Every prepared version. Preparing it again adds a row and changes no other.
create table sounds.take (
    id           uuid primary key,
    recording_id uuid             not null references sounds.recording,
    number       integer          not null,
    created_at   timestamptz      not null,
    -- Chosen by the owner, or null for what the app found. Seconds of the original.
    wanted_from  double precision,
    wanted_to    double precision,
    -- What came out. Null until it is ready.
    from_second  double precision,
    to_second    double precision,
    gain_db      double precision,
    peak_before  double precision,
    peak_after   double precision,
    noise_db     double precision,
    flags        varchar(200),
    seconds      double precision,
    sample_rate  integer,
    channels     integer,
    bytes        bigint,
    checksum     varchar(64),
    -- Loudest value of each part, from 0 to 100, as comma separated numbers.
    peaks        text,
    source_peaks text,
    process      integer,
    settings     varchar(300),
    unique (recording_id, number)
);
