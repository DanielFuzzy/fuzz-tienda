# 38. A finger moves the row

Status: accepted, 2026-12-28. Adds to [ADR 0023](0023-looking-into-a-column-and-the-public-collection.md)

## Context

Most visitors come with a phone. In a column they could only swipe sideways, and nothing moved until the finger had
left. Up and down, the way in which the cymbals stand behind each other, scrolled the page.

## Decision

**The row follows the finger up and down.** Down brings the next cymbal from the back, up returns to the one before.
After a flick it glides on over several. It always comes to rest on one cymbal.

**At the ends the finger scrolls the page.** The picture fills most of a phone, and nobody may get stuck on it. The
browser allows this decision only at the start of a movement, so a movement that began in the row stays there.

**The page learns only where a movement ends.** On the way the row itself shows the name. Browsers limit how often the
address may change, and the details below would flicker.

**No library, no zoom, no turning.** The owner wants to leaf through first. Swiping sideways, the buttons, the wheel and
the keys work as before, so nothing depends on a gesture.

## Consequences

- The private storage page uses the same row and gets the same movement.
- Who stands at the first cymbal and wants to scroll the page up has to do that beside the picture.
