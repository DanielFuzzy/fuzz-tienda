# 13. Scan a cymbal

Status: accepted, 2026-12-24. Changes parts of [ADR 0010](0010-ai-ingestion.md).

## Context

The owner wants to register a cymbal by uploading pictures, with the form filled in beforehand and the
best picture chosen, and wants to use OpenAI. So far suggestions had to be asked for and accepted one by
one, only Claude was supported, and text in an unfinished form was lost.

## Decision

**One button.** "Scan a cymbal" chooses or takes photos, opens a draft, uploads them and starts the
analysis. Pressing it is the owner's request to send the photos; the registration page names the
recipient. The button is there without a key too. The page then says what is missing, and the photos are
kept for a registration by hand.

**Filled in, not saved.** Values the provider calls clear or likely go into the form. These wait for a
click: uncertain values, sources that disagree, and the condition with its damage, because an assessment
is a lasting record of what the owner saw. What the owner typed is never replaced. Only "Register cymbal"
puts anything into the collection. A prefilled value that the owner leaves as it is and registers counts
as accepted, a changed one as edited.

**Main picture.** The provider names the photo that would represent the cymbal best. It becomes the main
picture unless the owner has chosen one, and the owner can change it before and after registering.

**OpenAI by default, Claude by a setting.** `CYMBAL_AI_PROVIDER` selects the implementation of
`CymbalAnalyst`. Both get the same instructions and answer in the same shape. OpenAI is used through its
official SDK and the Responses API, with `gpt-6.3-astra`, the model its documentation recommends.
`CYMBAL_AI_MODEL` can name a cheaper one.

**Drafts keep the form.** Once a second the page compares the form with what is stored, and sends it if it
differs. The backend stores it as text that only the frontend understands, and deletes it when the draft
is finished.

## Consequences

Requests ask OpenAI not to store the answer. It may still keep them for up to 30 days to detect abuse.

Neither provider has been tried with a real key, so the quality is unknown; tests use stand-ins. Size and
weight can't be measured from a photo. They are suggested only when they are written somewhere.

Changing the format of the stored form can make older drafts lose typed text. Files and suggestions are
not affected.
