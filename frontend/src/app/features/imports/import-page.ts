import { NgTemplateOutlet } from '@angular/common';
import { httpResource } from '@angular/common/http';
import { Component, computed, inject, input, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { describeError } from '../../core/api/problem';
import { LocalDatePipe, TranslatePipe, t } from '../../shared/i18n/i18n';
import { Messages } from '../../shared/messages';
import { formatDifference, formatMoney } from '../../shared/money';
import { Questions } from '../../shared/questions';
import { Typed } from '../../shared/unsaved';
import { CymbalSummary } from '../collection/collection.api';
import { daysUntil, today, trackingPage } from '../deliveries/deliveries.api';
import { CymbalPicker, nameOf } from '../qr/cymbal-picker';
import {
  AMOUNT_NAMES,
  EBAY_AMOUNTS,
  ESTAFETA_ACCOUNT,
  ESTAFETA_AMOUNTS,
  ESTAFETA_TRACKING,
  ImportCosts,
  ImportStep,
  ImportView,
  ImportsApi,
  NO_COSTS,
  Numbers,
  SELLER_MESSAGE,
  STEPS,
  STEP_NAMES,
  WAITING_FOR,
  alreadyBought,
  amount,
} from './imports.api';

/**
 * One purchase from the United States: what to do now, what has happened, and every payment. Each
 * step is a note of the owner's. Nothing here pays, or writes to anybody.
 */
@Component({
  selector: 'cv-import-page',
  imports: [CymbalPicker, LocalDatePipe, NgTemplateOutlet, RouterLink, TranslatePipe, Typed],
  templateUrl: './import-page.html',
  styleUrl: './import-page.scss',
})
export class ImportPage {
  private readonly api = inject(ImportsApi);
  private readonly messages = inject(Messages);
  private readonly questions = inject(Questions);

  readonly id = input.required<string>();

  protected readonly journey = httpResource<ImportView>(() => `/api/imports/${this.id()}`);
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly editing = signal(false);
  protected readonly cancelling = signal(false);
  protected readonly askedForReceipt = signal(false);
  protected readonly cymbal = signal<CymbalSummary | null>(null);
  /** The chosen cymbal has a purchase, so that it can only be linked. */
  protected readonly onlyLink = signal(false);

  protected readonly describeError = describeError;
  protected readonly steps = STEPS;
  protected readonly stepNames = STEP_NAMES;
  protected readonly waiting = WAITING_FOR;
  protected readonly amountNames = AMOUNT_NAMES;
  protected readonly ebayAmounts = EBAY_AMOUNTS;
  protected readonly estafetaAmounts = ESTAFETA_AMOUNTS;
  protected readonly allAmounts = [...EBAY_AMOUNTS, ...ESTAFETA_AMOUNTS];
  protected readonly estafetaAccount = ESTAFETA_ACCOUNT;
  protected readonly estafetaTracking = ESTAFETA_TRACKING;
  protected readonly ebayPurchases = 'https://www.ebay.com/mye/myebay/purchase';
  protected readonly sellerMessage = SELLER_MESSAGE;
  protected readonly nameOf = nameOf;
  protected readonly day = today();

  protected readonly tracking = computed(() => {
    const numbers = this.journey.hasValue() ? this.journey.value().numbers : null;
    return numbers
      ? trackingPage({ carrier: numbers.carrier, trackingNumber: numbers.tracking })
      : null;
  });

  protected dayOf(one: ImportView, step: ImportStep): string | null {
    return one.steps.find((each) => each.step === step)?.on ?? null;
  }

  protected earliest(one: ImportView): string {
    return one.steps[one.steps.length - 1].on;
  }

  protected usd(value: number | null): string {
    return value === null ? '–' : formatMoney({ amount: value, currency: 'USD' });
  }

  /** What was paid beyond the quote, or null when one of the two isn't known completely. */
  protected difference(paid: number | null, expected: number | null): string | null {
    return paid === null || expected === null || Math.abs(paid - expected) < 0.005
      ? null
      : formatDifference({ amount: paid - expected, currency: 'USD' });
  }

  protected days(day: string): string {
    const left = daysUntil(day);
    if (left < 0) {
      return t('over since {0} days', -left);
    }
    return left === 0 ? t('today is the last day') : t('{0} days left', left);
  }

  protected urgent(day: string): boolean {
    return daysUntil(day) < 4;
  }

  protected async copy(text: string): Promise<void> {
    try {
      await navigator.clipboard.writeText(text);
      this.messages.say(t('Copied'));
    } catch {
      this.messages.say(t('It can’t be copied here. Select the text and copy it.'));
    }
  }

  /** Writes the amounts of the quote into the form. The owner still checks and saves them. */
  protected asQuoted(form: HTMLFormElement, one: ImportView): void {
    for (const part of ['fee', 'importTax', 'iva'] as const) {
      (form.elements.namedItem(part) as HTMLInputElement).value = String(one.expected[part] ?? '');
    }
  }

  protected advance(form: HTMLFormElement, one: ImportView, step: ImportStep): Promise<void> {
    const text = (name: string) => read(form, name)?.trim() || null;
    const numbers: Partial<Numbers> = {
      carrier: text('carrier'),
      tracking: text('tracking'),
      operation: text('operation'),
      estafeta: text('estafeta'),
    };
    const costs = amounts(form);
    return this.act(() =>
      this.api.advance(
        one,
        step,
        read(form, 'on')!,
        numbers,
        step === 'CHARGED'
          ? { fee: costs.fee, importTax: costs.importTax, iva: costs.iva, other: costs.other }
          : null,
      ),
    );
  }

  protected receipt(form: HTMLFormElement, one: ImportView, what: 'request' | 'sent') {
    return this.act(async () => {
      await this.api.receipt(one, what, read(form, 'on')!);
      this.askedForReceipt.set(false);
    });
  }

  protected async undo(one: ImportView): Promise<void> {
    const sure = await this.questions.ask({
      title: t('Take back "{0}"?', STEP_NAMES[one.step]),
      detail: t('What you entered for this step is removed. The steps before it stay.'),
      yes: t('Take it back'),
      no: t('Keep it'),
    });
    if (sure) {
      await this.act(() => this.api.undo(one));
    }
  }

  protected choose(cymbal: CymbalSummary | null): void {
    this.cymbal.set(cymbal);
    this.onlyLink.set(false);
    this.error.set(null);
  }

  protected async register(form: HTMLFormElement, one: ImportView): Promise<void> {
    const day = read(form, 'on')!;
    await this.act(async () => {
      try {
        await this.api.register(one, this.cymbal()!.id, day, this.onlyLink());
      } catch (error) {
        this.onlyLink.set(this.onlyLink() || alreadyBought(error));
        throw error;
      }
    });
  }

  protected save(form: HTMLFormElement, one: ImportView): Promise<void> {
    const text = (name: string) => read(form, name)?.trim() || null;
    return this.act(async () => {
      await this.api.edit(one, {
        name: text('name') ?? '',
        orderNumber: text('order'),
        note: text('note'),
        paid: amounts(form),
        numbers: {
          carrier: text('carrier'),
          tracking: text('tracking'),
          operation: text('operation'),
          estafeta: text('estafeta'),
        },
      });
      this.editing.set(false);
    });
  }

  protected cancel(form: HTMLFormElement, one: ImportView): Promise<void> {
    return this.act(async () => {
      await this.api.cancel(one, read(form, 'on')!, read(form, 'reason')?.trim() || null);
      this.cancelling.set(false);
    });
  }

  protected reopen(one: ImportView): Promise<void> {
    return this.act(() => this.api.reopen(one));
  }

  protected charged(one: ImportView): boolean {
    return this.dayOf(one, 'CHARGED') !== null;
  }

  private async act(step: () => Promise<unknown>): Promise<void> {
    this.busy.set(true);
    this.error.set(null);
    try {
      await step();
      this.journey.reload();
    } catch (error) {
      this.error.set(describeError(error));
    } finally {
      this.busy.set(false);
    }
  }
}

/** Null for a field that this form doesn't have. */
function read(form: HTMLFormElement, name: string): string | null {
  return (form.elements.namedItem(name) as HTMLInputElement | null)?.value ?? null;
}

function amounts(form: HTMLFormElement): ImportCosts {
  const costs = { ...NO_COSTS };
  for (const part of [...EBAY_AMOUNTS, ...ESTAFETA_AMOUNTS]) {
    costs[part] = amount(read(form, part) ?? '');
  }
  return costs;
}
