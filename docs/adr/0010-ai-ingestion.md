# 10. AI-assisted registration

Status: accepted, 2026-12-24. [ADR 0013](0013-scan-a-cymbal.md) changes the provider, how suggestions reach
the form, when files are sent, and that typed text is kept.

## Context

Typing in a cymbal is tedious, and much of it can be read from photos, receipts and listings. The
owner wants suggestions, and decided that nothing may be saved without their confirmation. No account
with an AI provider exists yet.

## Decision

**Files before the cymbal.** A draft (`IngestionSession`) collects files and pasted text. The files
wait in a media *intake* and keep their keys when the cymbal is registered. Drafts can be continued
later, and they are useful without any AI.

**Suggestions are not data.** An analysis only stores proposals: value, confidence, evidence and the
file it comes from. The interface puts one into the form when the owner chooses it. Values that make
no sense, or that name no real source, are dropped before the review.

**One confirmation.** `POST /api/ingestions/{id}/confirmation` is the only way from a draft into the
collection. It registers the cymbal, its assessment, its purchase and the files in one transaction,
and records for each proposal whether it was accepted, edited, rejected or never looked at.

**Provider behind a port.** `CymbalAnalyst` is the port, `ClaudeAnalyst` the only class that knows
Anthropic. It uses the official SDK, structured output and `claude-opus-5-6`, which can be changed by
configuration. If a safety filter stops that model, Anthropic lets another of its models answer.

**No key, no suggestions.** Without `CYMBAL_AI_API_KEY`, or with the placeholder `change-me`, the
interface says that suggestions are not set up. There is no imitation of an answer.

**Privacy.** Files are sent only when the owner presses the button, which names the recipient.
Pictures go in their mid-sized version, without location; PDF files go complete. The model requires
that Anthropic may keep requests for 30 days.

**Cost.** Only failures that waiting can fix are repeated: up to five attempts through the outbox,
each with one repetition by the SDK. A refused key, a billing problem or an unusable answer ends the
analysis at once.

## Consequences

The quality of the suggestions is unknown until a real key is used; tests talk to a stand-in. Text
inside pictures could try to steer the model. The worst result is a wrong suggestion on the review
screen, because the answer can only fill the listed fields and changes nothing by itself.

What the owner typed into the form is not part of a draft and is lost when the page is left. Files,
pasted text and suggestions are kept.
