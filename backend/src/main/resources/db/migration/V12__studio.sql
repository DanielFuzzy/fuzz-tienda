create schema studio;

-- One photo on its way to a studio picture. The files (mask, preview) are in S3 beside the photo.
create table studio.photo (
    id            uuid primary key,
    -- Refer to collection.cymbal_asset and media.asset. Contexts do not share constraints.
    cymbal_id     uuid         not null,
    source_id     uuid         not null,
    created_at    timestamptz  not null,
    status        varchar(20)  not null,
    -- A suggestion until the owner has accepted the photo.
    view          varchar(20),
    failure       varchar(500),
    width         integer,
    height        integer,
    subject_share double precision,
    rim_in_sight  double precision,
    roundness     double precision,
    hole_found    boolean,
    edge_width    double precision,
    fingerprint   bigint,
    version       bigint       not null,
    check (status <> 'ACCEPTED' or view is not null),
    check (status not in ('NEEDS_REVIEW', 'ACCEPTED') or width is not null)
);
create unique index photo_source_uk on studio.photo (source_id) where status <> 'REJECTED';
create index photo_cymbal_ix on studio.photo (cymbal_id);
