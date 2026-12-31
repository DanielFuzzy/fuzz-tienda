# 60. The emails of the shop

Status: accepted, 2026-12-31. Builds on [ADR 0058](0058-client-and-admin-accounts.md).

## Context

Accounts had one email, the link that confirms an address, written inside the module `access`. A forgotten password
could not be set again, and the shop is bought with its own domain for email. Orders will need emails too, once
there is a checkout.

## Decision

- A new module `email` writes and sends **every email of the shop**. Others hand it one of the records in
  `email.api.ShopEmail`, which say what goes in, and `ShopEmails` sends it. The module knows no other module.
- **Accounts:** a welcome after signing up, with the link that confirms the email for a password account; a new link
  to confirm; a link that sets a new password; a notice that the password changed; a notice to a new admin; and a
  goodbye when an account is deleted. **Orders:** received (with the payment or waiting for it), paid, shipped,
  cancelled, and a notice to the shop. They are sent since [ADR 0061](0061-stripe-hosted-checkout.md).
- **Spanish or English**, as the account chose. Each email is HTML that mail programs show alike (tables, inline
  styles, the logo from the site, the shop's violet on a light ground) and plain text. Whatever people typed is
  escaped, and only web addresses become links.
- **Off until set up.** Without the key of Resend (`CYMBAL_MAIL_API_KEY`) or a sender, an email is only noted in the
  log, and written there in full, links included, only in the `dev` profile. Accounts have their sender
  (`CYMBAL_ACCOUNT_MAIL_FROM`) and orders theirs (`CYMBAL_ORDER_MAIL_FROM`, otherwise the same). Answers go to
  `CYMBAL_MAIL_REPLY_TO` when set, and only then do the emails invite them.
- **Emails nobody waits for go after the transaction commits, in the background**, so that signing up or asking for a
  password link takes as long whether an email goes out or not. A new link to confirm, asked for on the account page,
  goes at once, so the page can say whether it went.
- **A forgotten password:** `POST /api/auth/password/forgot` answers the same for any email, saying only whether
  emails go out at all, and always counts towards the limit on attempts. An account gets at most one link a minute.
  The link is a random token, of which only a hash is kept in `access.password_reset`, one per account; it works for
  an hour and once. `POST /api/auth/password/reset` sets the password, counts the email as confirmed (the link
  proves it), ends the other sessions through the password's fingerprint, applies a waiting admin grant and signs
  in. Google accounts can set a password this way. The owner's password stays in the settings, so his email never
  gets a link.
- **Changing the password** on the account page needs the current one, at `POST /api/me/password`, limited like
  signing in. The other sessions end; this one goes on.
- **Previews:** admins see every email with made-up contents at `/api/emails/previews/{name}`, as HTML or text, and
  on the page **Emails**, which also says whether emails go out.

## Consequences

Nothing changes for anybody until the domain is verified at Resend and the settings exist; then the emails go out at
once. A checkout only has to hand the module an order. The sender of the confirmation, `CYMBAL_ACCOUNT_MAIL_FROM`,
keeps its name, but now lives under `cymbal-vault.email`. Mail can't be read back, so the tests check what is handed
to the mail service, not what arrives.
