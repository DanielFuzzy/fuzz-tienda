# 58. Accounts for clients and admins

Status: accepted, 2026-12-31. Replaces [ADR 0003](0003-single-owner-access.md). Issue
[#114](https://github.com/DanielFuzzy/fuzz-tienda/issues/114)

## Context

Until now one owner, whose name and password hash are settings, was the only person who could sign in, and every
session was his. Clients should get accounts of their own, other people should be able to help as admins, and
signing in with Google should be possible besides an email and a password.

## Decision

- Accounts live in `access.account`. There are exactly **two roles, `CLIENT` and `ADMIN`**. The owner is an admin with
  the owner flag, not a third kind of user.
- **The owner stays tied to the settings**, so that no data can lock him out. On every start his row follows
  `CYMBAL_OWNER_USERNAME` and `CYMBAL_OWNER_EMAIL`. His password hash stays in `CYMBAL_OWNER_PASSWORD_HASH` and is
  never copied into the table. He signs in with his username or his email, and with Google at his email. An account
  that somebody else made with his email gives way to his.
- **Ways in:** Spring's form sign-in at `/api/auth/login` takes an email, or the owner's username, and a password.
  `/api/auth/signup` makes a client. `/api/auth/google` takes the ID token of Google's button, checks its signature
  against Google's keys, its issuer, its audience (`CYMBAL_GOOGLE_CLIENT_ID`) and its expiry, and then signs in the
  account with that Google subject, links the account with the same email only if Google vouches for the email, or
  makes a client. Linking an account whose email nobody had proved drops its password, because a stranger may have
  set it. All three ways in share the limit on attempts.
- **Google is off until its client ID is set.** Then `/api/auth/providers` says so, the button doesn't show,
  `/api/auth/google` answers 404 and the browser policy allows nothing of Google. With it, the policy allows
  `https://accounts.google.com/gsi/` for the script, its styles, its frame and its calls, and the referrer policy
  becomes `strict-origin-when-cross-origin`, which the button needs.
- **Admin rights apply only to a confirmed email**, otherwise anybody could register an address before its owner
  and become admin. Google's word counts, and so does the link of a confirmation email, which is sent through Resend
  once `CYMBAL_ACCOUNT_MAIL_FROM` is set. A grant to an email without a confirmed account waits in
  `access.admin_grant` and applies when there is one. Every grant, wait, application, removal and withdrawal is kept
  in `access.admin_change` with who did it.
- **Sessions** hold the account's id, its session version and a fingerprint of its password, as text. The role is read
  again at every request, so a new admin sees the private area at once. Taking admin rights away, linking Google and
  a new password raise the version or change the fingerprint, which ends the account's other sessions at once.
  Sessions from before this decision stay the owner's while his settings stay the same.
- **Rules:** a client may use the shop, `/api/me` and the ways in. Everything else below `/api` is for admins, and
  `/api/admins` only for the owner. A test walks every address of every controller with a client.
- What other modules record as the author of a change is the owner's username for him, as before, and the email for
  everybody else.

## Consequences

The owner keeps signing in exactly as before, and can't lose his rights through the data. Admins see everything the
owner sees, costs and profits included, except the admins page. Clients have accounts but nothing to do with them yet
beyond their name and deleting them. Confirming a password account needs a sending address with Resend; without one,
password accounts stay unconfirmed and can't become admins, while Google accounts can. There is no password reset yet.
