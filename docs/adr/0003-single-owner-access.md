# 3. Single-owner session access

Status: accepted, 2026-12-24

## Context

The account model and the authentication provider are undecided, but the API must never be public.

## Decision

Use Spring Security with one owner account whose name and bcrypt hash come from the environment.
The browser holds an HttpOnly, SameSite session cookie, and changes need a CSRF token. Every route
requires sign-in except health, the session check and sign-in itself. Without credentials in the
configuration the application does not start.

## Consequences

There are no tokens in browser storage and no external provider. The frontend must share an origin
with the API. Sessions live in memory, so a restart signs the owner out and only one instance can
run. Changing the password means changing the environment. Repeated sign-in attempts are not limited
yet; that must be added before production. The `access` module can be replaced by an OpenID Connect
login without touching business modules.
