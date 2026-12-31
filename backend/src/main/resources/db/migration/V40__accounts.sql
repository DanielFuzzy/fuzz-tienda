-- Accounts of clients and admins (ADR 0058). The owner is an admin with the owner flag, tied to
-- the settings: his password stays there, and his row is made again on every start.
create table access.account (
    id              uuid         primary key,
    -- Lower case. Only the owner may be without one, until his email is set.
    email           varchar(320) unique check (email = lower(email)),
    email_verified  boolean      not null default false,
    display_name    varchar(100) not null,
    -- bcrypt. Empty for accounts that sign in with Google only, and for the owner.
    password_hash   varchar(100),
    google_subject  varchar(255) unique,
    role            varchar(10)  not null check (role in ('CLIENT', 'ADMIN')),
    owner           boolean      not null default false,
    language        varchar(5)   not null default 'es',
    -- Raised when the account's sessions have to end: a role taken away, a new password, a link.
    session_version integer      not null default 0,
    created_at      timestamptz  not null,
    last_sign_in_at timestamptz,
    disabled        boolean      not null default false,
    check (email is not null or owner),
    check (not owner or role = 'ADMIN')
);
create unique index account_only_one_owner on access.account (owner) where owner;

-- Admin rights for an email that has no confirmed account yet. They apply once it has one.
create table access.admin_grant (
    email      varchar(320) primary key check (email = lower(email)),
    granted_by varchar(320) not null,
    granted_at timestamptz  not null
);

-- Who gave and took admin rights, and when.
create table access.admin_change (
    id      bigserial    primary key,
    email   varchar(320) not null,
    change  varchar(10)  not null check (change in ('GRANTED', 'WAITING', 'APPLIED', 'REVOKED', 'WITHDRAWN')),
    by_whom varchar(320) not null,
    at      timestamptz  not null
);
create index admin_change_email_ix on access.admin_change (email);

-- Links that confirm the email of a password account. Only a hash of the token is kept.
create table access.email_confirmation (
    token_hash char(64)     primary key,
    account_id uuid         not null references access.account (id) on delete cascade,
    email      varchar(320) not null,
    expires_at timestamptz  not null
);
create index email_confirmation_account_ix on access.email_confirmation (account_id);
