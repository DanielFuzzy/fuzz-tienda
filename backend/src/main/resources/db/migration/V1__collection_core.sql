-- Each bounded context owns one schema. No foreign key may cross a schema boundary.
create schema collection;

create table collection.manufacturer (
    id      uuid primary key,
    name    varchar(120) not null,
    country varchar(80),
    version bigint       not null
);
create unique index manufacturer_name_uk on collection.manufacturer (lower(name));

create table collection.cymbal_model (
    id              uuid primary key,
    manufacturer_id uuid          not null references collection.manufacturer (id),
    product_line    varchar(120)  not null,
    name            varchar(120)  not null,
    type            varchar(20)   not null,
    diameter_inches numeric(4, 2) not null check (diameter_inches between 4 and 80),
    alloy           varchar(80),
    version         bigint        not null
);
create unique index cymbal_model_identity_uk
    on collection.cymbal_model (manufacturer_id, lower(product_line), lower(name), diameter_inches);

create table collection.cymbal_asset (
    id              uuid primary key,
    model_id        uuid        not null references collection.cymbal_model (id),
    nickname        varchar(120),
    serial_number   varchar(120),
    weight_grams    integer check (weight_grams > 0),
    production_year integer,
    finish          varchar(80),
    markings        varchar(500),
    notes           varchar(4000),
    registered_at   timestamptz not null,
    archive_reason  varchar(30),
    archived_at     timestamptz,
    version         bigint      not null,
    check ((archive_reason is null) = (archived_at is null))
);
create index cymbal_asset_model_ix on collection.cymbal_asset (model_id);
create index cymbal_asset_registered_ix on collection.cymbal_asset (registered_at desc);

create table collection.condition_assessment (
    id          uuid primary key,
    cymbal_id   uuid        not null references collection.cymbal_asset (id),
    assessed_on date        not null,
    grade       varchar(20) not null,
    notes       varchar(4000),
    recorded_at timestamptz not null
);
create index condition_assessment_history_ix
    on collection.condition_assessment (cymbal_id, assessed_on desc, recorded_at desc);

create table collection.condition_defect (
    assessment_id uuid        not null references collection.condition_assessment (id),
    position      integer     not null,
    type          varchar(20) not null,
    description   varchar(500),
    primary key (assessment_id, position)
);

-- Assessments are historical evidence: the database refuses to rewrite them.
create function collection.reject_history_change() returns trigger
    language plpgsql as
$$
begin
    raise exception 'Condition history is append-only (% on %)', tg_op, tg_table_name;
end;
$$;

create trigger condition_assessment_append_only
    before update or delete on collection.condition_assessment
    for each row execute function collection.reject_history_change();

create trigger condition_defect_append_only
    before update or delete on collection.condition_defect
    for each row execute function collection.reject_history_change();
