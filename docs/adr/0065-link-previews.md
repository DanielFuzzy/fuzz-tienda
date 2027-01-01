# 65. Links to a cymbal show the cymbal

Status: accepted, 2027-01-01. Builds on [ADR 0062](0062-share-cymbal-pages.md).

## Context

The shop sells through links that people send each other. WhatsApp, Facebook and others build the preview of a link from
the HTML of the page and don't run the application, which was the same empty page at every address.

## Decision

- The backend, which serves the application anyway, writes the title, the description and the picture into `index.html`
  for the pages of the shop. There is no rendering on a server beyond that, and no new service.
- It asks the shop window for the cymbal, by the same rules as visitors see it. What is not on show, and every other
  page of the shop, shows the shop itself. The answer is always the application, never an error.
- The price is only in the preview of what can be bought, in the currency the shop has set. Previews are in Spanish,
  because whoever builds them doesn't say which language the reader wants.

## Consequences

- Apps keep a preview for a while, so an old price or a sold cymbal can still be seen in an earlier message.
- Pictures are WebP, like everywhere in the shop. An app that can't show them leaves the picture out.
- The Angular server of the development has no previews.
