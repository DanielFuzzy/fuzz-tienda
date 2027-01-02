import { httpResource } from '@angular/common/http';
import { Component, computed, inject, input, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { describeError } from '../../core/api/problem';
import { LocalDatePipe, TranslatePipe } from '../../shared/i18n/i18n';
import { Money, formatMoney } from '../../shared/money';
import { CONDITIONS, CorrectionInput, FORMATS, OfferDetail, ScoutApi, safeLink } from './scout.api';
import { MakeOffer } from './make-offer';
import { QuoteCard } from './quote-card';
import { QuoteSteps } from './quote-steps';

/**
 * One find of Gear Scout on a page of its own, with every step of what it costs delivered in
 * Mexico, so that the owner can check the calculation before buying.
 */
@Component({
  selector: 'cv-find-page',
  imports: [LocalDatePipe, MakeOffer, QuoteCard, QuoteSteps, RouterLink, TranslatePipe],
  templateUrl: './find-page.html',
  styleUrl: './find-page.scss',
})
export class FindPage {
  private readonly api = inject(ScoutApi);

  readonly id = input.required<string>();

  protected readonly detail = httpResource<OfferDetail>(
    () => `/api/marketwatch/opportunities/${this.id()}`,
  );
  protected readonly offer = computed(() => this.detail.value()?.offer ?? null);
  protected readonly quote = computed(() => this.offer()?.quote ?? null);
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly conditions = CONDITIONS;
  protected readonly formats = FORMATS;
  protected readonly safeLink = safeLink;
  protected readonly formatMoney = formatMoney;
  protected readonly describeError = describeError;

  protected money(amount: Money | null): string {
    return amount ? formatMoney(amount) : '–';
  }

  protected async correct(correction: CorrectionInput): Promise<void> {
    const offer = this.offer();
    if (!offer) {
      return;
    }
    await this.act(() => this.api.correct(offer, correction));
  }

  protected async refresh(): Promise<void> {
    const offer = this.offer();
    if (!offer) {
      return;
    }
    await this.act(() => this.api.refresh(offer));
  }

  private async act(step: () => Promise<unknown>): Promise<void> {
    this.busy.set(true);
    this.error.set(null);
    try {
      await step();
      this.detail.reload();
    } catch (error) {
      this.error.set(describeError(error));
    } finally {
      this.busy.set(false);
    }
  }
}
