import { httpResource } from '@angular/common/http';
import { Component, inject, signal } from '@angular/core';
import { describeError } from '../../core/api/problem';
import { LocalDatePipe, TranslatePipe } from '../../shared/i18n/i18n';
import { drawnFigure } from './gift-figures';
import { GiftForm } from './gift-form';
import { CLAIM_STAGES, Claim, GiftsApi, OwnedGift, STAGES, ownPicture } from './gifts.api';

/** Gifts that visitors can find in the display cases, and what they have found. */
@Component({
  selector: 'cv-gifts-page',
  imports: [GiftForm, LocalDatePipe, TranslatePipe],
  templateUrl: './gifts-page.html',
  styleUrl: './gifts-page.scss',
})
export class GiftsPage {
  private readonly api = inject(GiftsApi);

  protected readonly describeError = describeError;
  protected readonly stages = STAGES;
  protected readonly claimStages = CLAIM_STAGES;
  protected readonly gifts = httpResource<OwnedGift[]>(() => '/api/gifts');
  protected readonly code = signal('');
  protected readonly claims = httpResource<Claim[]>(() => ({
    url: '/api/gifts/claims',
    params: { code: this.code() },
  }));
  /** The id of the gift that is being changed, "new", or null. */
  protected readonly editing = signal<string | null>(null);
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);

  protected readonly picture = (gift: OwnedGift) =>
    drawnFigure(gift.details.figure) ?? (gift.hasPicture ? ownPicture(gift) : null);

  protected saved(): void {
    this.editing.set(null);
    this.reload();
  }

  protected step(gift: OwnedGift, step: 'pause' | 'resume'): Promise<void> {
    return this.run(() => this.api.step(gift, step));
  }

  protected handle(claim: Claim, step: 'confirmation' | 'delivery' | 'release'): Promise<void> {
    return this.run(() => this.api.handle(claim, step));
  }

  private reload(): void {
    this.gifts.reload();
    this.claims.reload();
  }

  private async run(action: () => Promise<unknown>): Promise<void> {
    this.busy.set(true);
    this.error.set(null);
    try {
      await action();
    } catch (error) {
      this.error.set(describeError(error));
    }
    this.reload();
    this.busy.set(false);
  }
}
