create schema messaging;

-- Work that must survive a restart. A row is written in the same transaction as the change that
-- needs it, and deleted once the work is done. Rows with failed_at have used up their attempts.
create table messaging.outbox (
    id           uuid primary key,
    topic        varchar(60) not null,
    subject_id   uuid        not null,
    created_at   timestamptz not null,
    available_at timestamptz not null,
    attempts     integer     not null default 0,
    failed_at    timestamptz
);
create index outbox_due_ix on messaging.outbox (available_at) where failed_at is null;

create schema media;

-- Only facts about files. The files themselves live in S3, under keys derived from these columns.
create table media.asset (
    id              uuid primary key,
    -- Refers to collection.cymbal_asset. No foreign key, because contexts do not share constraints.
    cymbal_id       uuid         not null,
    kind            varchar(20)  not null,
    status          varchar(20)  not null,
    file_name       varchar(255) not null,
    size_bytes      bigint       not null check (size_bytes > 0),
    -- What the content really is. Unknown until the upload has been checked.
    format          varchar(20),
    requested_at    timestamptz  not null,
    uploaded_at     timestamptz,
    failure         varchar(500),
    caption         varchar(500),
    taken_on        date,
    microphone      varchar(200),
    distance        varchar(200),
    room            varchar(200),
    technique       varchar(200),
    cover_chosen_at timestamptz,
    removed_at      timestamptz,
    version         bigint       not null,
    check (status = 'PENDING' or (format is not null and uploaded_at is not null))
);
create index asset_cymbal_ix on media.asset (cymbal_id) where removed_at is null;
create index asset_pending_ix on media.asset (requested_at) where status = 'PENDING';

create table media.variant (
    asset_id   uuid        not null references media.asset (id) on delete cascade,
    variant    varchar(20) not null,
    width      integer     not null check (width > 0),
    height     integer     not null check (height > 0),
    size_bytes bigint      not null check (size_bytes > 0),
    primary key (asset_id, variant)
);
