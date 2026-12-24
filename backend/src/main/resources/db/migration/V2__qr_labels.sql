create schema identity;

create table identity.qr_label (
    id            uuid primary key,
    origin        varchar(20) not null,
    payload       text        not null,
    lookup_key    varchar(64) not null,
    public_code   varchar(16),
    status        varchar(20) not null,
    -- Refers to collection.cymbal_asset. No foreign key, because contexts do not share constraints.
    cymbal_id     uuid,
    registered_at timestamptz not null,
    version       bigint      not null,
    constraint qr_label_code_matches_origin check ((origin = 'GENERATED') = (public_code is not null)),
    constraint qr_label_assignment_matches_status check ((status = 'ASSIGNED') = (cymbal_id is not null))
);

-- One code identifies one label, and a cymbal carries at most one label.
create unique index qr_label_lookup_key_uk on identity.qr_label (lookup_key);
create unique index qr_label_public_code_uk on identity.qr_label (public_code);
create unique index qr_label_cymbal_uk on identity.qr_label (cymbal_id);
create index qr_label_browse_ix on identity.qr_label (status, registered_at desc);
