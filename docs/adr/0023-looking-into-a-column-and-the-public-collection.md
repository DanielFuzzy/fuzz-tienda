# 23. Looking into a column, and the public collection

Status: accepted, 2026-12-26. Partly replaced by [ADR 0026](0026-a-shop-window-for-the-two-cases.md): who is public,
how visitors browse, and how they get in touch. Continues [ADR 0021](0021-drawers.md) and
[ADR 0018](0018-finished-studio-pictures.md)

## Context

A click on a column only changed a list beside the case. The owner wants to move closer, see the real cymbals of
that column one behind the other and leaf through them. Visitors should be able to explore the whole collection in
a similar way, whether something is for sale or not, without learning anything private.

## Decision

**One scene, two uses.** `CymbalRow` draws a padded column with cymbals behind each other. It only knows names,
sizes and pictures, so the storage page and the public pages can share it. It is made of ordinary buttons with CSS
transforms. WebGL would cost more, and keyboard and screen readers would need a second interface.

**Hovering previews, clicking chooses.** Under the pointer a cymbal rises and shows its name. The area that reacts
does not move, otherwise the pointer would lose it. A click brings it to the front, a second one opens its page.
Wheel, arrow keys, buttons, a rail and swiping do the same as clicking.

**Looking changes nothing.** The scene has no way to write. Moving and taking out keep their own confirmed steps.

**The address knows the column.** The browser's back button leads out of it, like Escape and the back button in
the picture. With reduced motion the change is immediate.

**A face is cut out of the owner's own photo.** When the owner accepts a cut-out as the whole front or back, the
worker applies its mask to the photo and stores a square, transparent picture from rim to rim. No pixel of the
cymbal is generated. Without a face the middle of its own photo is shown and the page says so. Without a photo a
plain cymbal stands in, and the page says that too. A side without a photo is not offered.

**The public collection is a module of its own.** `showroom` reads through small interfaces in the `api` packages of
`collection`, `sales`, `studio` and `media`. Those return only what may be public, so a new private field elsewhere
cannot slip through. Only `GET /api/showroom/**` is open.

**Pictures go through the application.** Visitors get neither signed links nor keys of the bucket. Only photos
and finished studio pictures are shown, never inspection pictures, receipts or recordings.

**For sale means approved.** A price appears after the owner has approved the listing. The page where that happens
says so. The link to Facebook appears once the listing is recorded as published with its address.

**What is not here yet is not shown**, unless it is offered. Its days are then shown as well. Sold and archived
cymbals leave the collection.

**Visitors browse by brand.** The rows are not the real columns, and nothing tells where a cymbal is kept.

## Consequences

- Everybody who knows the address can see all cymbals of the collection with their photos, weight and condition.
- Faces for photos that were accepted earlier are made after the update, through the slow queue.
- Visitors load the whole list at once. That suits some hundred cymbals, not many thousands.
- There is no form to ask about a cymbal. Facebook is the only way to get in touch.
- Search engines are neither invited nor kept out.
