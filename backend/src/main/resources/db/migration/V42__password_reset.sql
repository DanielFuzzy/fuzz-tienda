-- Links that set a new password, asked for on the sign-in page (ADR 0060). Only a hash of the
-- token is kept, and an account has one at a time. A new password, or the link used, takes it.
create table access.password_reset (
    token_hash char(64)     primary key,
    account_id uuid         not null unique references access.account (id) on delete cascade,
    email      varchar(320) not null,
    created_at timestamptz  not null,
    expires_at timestamptz  not null
);
