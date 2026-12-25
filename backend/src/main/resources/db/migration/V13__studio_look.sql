-- Backgrounds and logo for studio pictures. Rows never change; the newest one of each part counts.
create table studio.look (
    id         uuid primary key,
    number     bigint generated always as identity,
    part       varchar(20)      not null,
    -- The file is in S3. Rows that differ only in the placement share it.
    file_id    uuid             not null,
    -- Centre and longest side of the cymbal, as shares of the picture. Null for the logo.
    x          double precision,
    y          double precision,
    size       double precision,
    created_at timestamptz      not null,
    check ((part = 'LOGO') = (x is null) and (x is null) = (y is null) and (x is null) = (size is null))
);

-- The finished picture and what it was made with. Once approved, result_id is also in media.asset.
alter table studio.photo
    add column result_id     uuid,
    add column background_id uuid references studio.look,
    add column logo_id       uuid references studio.look,
    add check (status not in ('COMPOSING', 'COMPOSED', 'READY')
        or (view is not null and width is not null and result_id is not null and background_id is not null));
