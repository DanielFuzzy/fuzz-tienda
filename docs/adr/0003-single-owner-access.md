# 3. Single-owner session access

Status: replaced by [ADR 0058](0058-client-and-admin-accounts.md), 2026-12-31. Was accepted, 2026-12-24. [ADR 0012](0012-deployment.md) adds stored sessions and a limit on sign-in
attempts.

## Context

The account model and the authentication provider are undecided, but the API must never be public.

## Decision

Use Spring Security with one owner account whose name and bcrypt hash come from the environment.
The browser holds an HttpOnly, SameSite session cookie, and changes need a CSRF token. Every route
requires sign-in except health, the session check and sign-in itself. Without credentials in the
configuration the application does not start.

## Consequences

There are no tokens in browser storage and no external provider. The frontend must share an origin
with the API. Changing the password means changing the environment. The `access` module can be replaced by an OpenID Connect
login without touching business modules.
