-- The tables of Spring Session, so that signing in outlives a restart.
create schema access;

create table access.session (
    primary_id            char(36) primary key,
    session_id            char(36) not null,
    creation_time         bigint   not null,
    last_access_time      bigint   not null,
    max_inactive_interval int      not null,
    expiry_time           bigint   not null,
    principal_name        varchar(100)
);
create unique index session_id_uk on access.session (session_id);
create index session_expiry_ix on access.session (expiry_time);
create index session_principal_ix on access.session (principal_name);

-- Spring Session derives this name from the one above.
create table access.session_attributes (
    session_primary_id char(36)     not null references access.session (primary_id) on delete cascade,
    attribute_name     varchar(200) not null,
    attribute_bytes    bytea        not null,
    primary key (session_primary_id, attribute_name)
);
