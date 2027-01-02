# 71. The owner can set the selling price of a find, helped by earlier sales

Status: accepted, 2027-01-02. Builds on [ADR 0046](0046-sales-from-before-the-vault.md),
[ADR 0068](0068-profit-before-buying.md) and [ADR 0069](0069-finds-describe-themselves.md)

## Context

**Estimate profit** can search the web with an AI, which takes minutes and costs money. Often the owner knows what a
cymbal sells for, or has sold one like it. A price could be tried out before, but it was forgotten.

## Decision

**A price of the owner is kept for the find**, in `pricing.own_price`, in pesos. The find shows it with what it would
leave, and **Make an offer** counts with it before any estimate.

**Earlier sales help to choose it.** `Likeness` compares type, size, maker, line and model by fixed rules: the same type
and at most an inch of difference, and then the more names agree, the closer. The six closest are shown, from the sales
before the vault and those recorded in it, all in pesos. What the find is comes from the owner's earlier description, or
from the reading of ADR 0069. None of this asks an AI or searches the web.

**Prices of other finds are shown too**, after the sales of the same likeness and marked as no sale.

**It is no evidence.** A price that the owner only set never counts for a suggested price, since nobody paid it.

## Consequences

- The price of a sale is offered as it was, without a correction for its age or its condition.
- A sale whose model is no longer in the catalog is not found.
- What the title doesn't say can't be compared, so fewer names agree.
