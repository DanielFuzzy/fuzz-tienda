import { httpResource } from '@angular/common/http';
import { Typed } from '../../shared/unsaved';
import { Component, inject, input, linkedSignal, output, signal } from '@angular/core';
import {
  AbstractControl,
  FormArray,
  FormControl,
  FormGroup,
  ReactiveFormsModule,
  ValidatorFn,
  Validators,
} from '@angular/forms';
import { describeError } from '../../core/api/problem';
import { formatMoney } from '../../shared/money';
import { AcquisitionsApi, Currencies } from '../acquisitions/acquisitions.api';
import { CurrencySelect } from '../acquisitions/currency-select';
import { options } from '../collection/collection.api';
import {
  CONFIDENCES,
  Confidence,
  Estimate,
  LISTING_KINDS,
  METHODS,
  MarketListingInput,
  Method,
  ValuationApi,
  ValuationInput,
} from './valuation.api';
import { TranslatePipe, t } from '../../shared/i18n/i18n';

const MAX_LISTINGS = 20;
const today = () => new Date().toLocaleDateString('sv');
const notInFuture: ValidatorFn = (control: AbstractControl<string>) =>
  control.value > today() ? { future: true } : null;
const notBlank = Validators.pattern(/\S/);
const day = () =>
  new FormControl(today(), {
    nonNullable: true,
    validators: [Validators.required, notInFuture],
  });
const amount = () => new FormControl<number | null>(null, [Validators.required, Validators.min(0)]);

function listingGroup(currency: string) {
  return new FormGroup({
    title: new FormControl('', { nonNullable: true, validators: [Validators.required, notBlank] }),
    url: new FormControl<string | null>(null, Validators.pattern(/^\s*https?:\/\/\S+\s*$/i)),
    kind: new FormControl<keyof typeof LISTING_KINDS>('ASKED', { nonNullable: true }),
    price: amount(),
    currency: new FormControl(currency, { nonNullable: true, validators: Validators.required }),
    seenOn: day(),
  });
}
type ListingGroup = ReturnType<typeof listingGroup>;

/** A new estimate. The panel that shows the form does the saving. */
@Component({
  selector: 'cv-valuation-form',
  imports: [Typed, TranslatePipe, CurrencySelect, ReactiveFormsModule],
  templateUrl: './valuation-form.html',
  styleUrl: './valuation-form.scss',
})
export class ValuationForm {
  private readonly api = inject(ValuationApi);
  private readonly acquisitions = inject(AcquisitionsApi);

  readonly busy = input(false);
  readonly saved = output<ValuationInput>();
  readonly cancelled = output<void>();

  protected readonly methods = options(METHODS);
  protected readonly confidences = options(CONFIDENCES);
  protected readonly kinds = options(LISTING_KINDS);
  protected readonly money = formatMoney;
  protected readonly maxListings = MAX_LISTINGS;
  protected readonly today = today();
  protected readonly currencies = httpResource<Currencies>(() => '/api/currencies');
  /** The reporting currency arrives late, and must not replace what was chosen in the meantime. */
  protected readonly currency = linkedSignal<string, string>({
    source: () => (this.currencies.hasValue() ? this.currencies.value().reporting : null) ?? '',
    computation: (preset, previous) => previous?.value || preset,
  });
  protected readonly currencyMissing = signal(false);
  protected readonly working = signal(false);
  protected readonly problem = signal<string | null>(null);
  protected readonly estimate = signal<Estimate | null>(null);

  protected readonly form = new FormGroup({
    method: new FormControl<Method>('OWN_JUDGEMENT', { nonNullable: true }),
    amount: amount(),
    valuedOn: day(),
    confidence: new FormControl<Confidence>('MEDIUM', { nonNullable: true }),
    notes: new FormControl<string | null>(null),
  });
  protected readonly listings = new FormArray<ListingGroup>([]);

  protected comparing(): boolean {
    return this.form.controls.method.value === 'COMPARABLE_LISTINGS';
  }

  protected known(): string[] {
    return this.currencies.hasValue() ? this.currencies.value().known : [];
  }

  protected invalid(control: AbstractControl): boolean {
    return control.touched && control.invalid;
  }

  protected methodChanged(): void {
    if (this.comparing() && !this.listings.length) {
      this.addListing();
    }
  }

  protected addListing(): void {
    this.listings.push(listingGroup(this.currency()));
  }

  protected removeListing(index: number): void {
    this.listings.removeAt(index);
    this.estimate.set(null);
  }

  /** Fills in what is still empty, for the shops that allow it. */
  protected readPage(listing: ListingGroup): Promise<void> {
    const { url, title, price, currency } = listing.controls;
    url.markAsTouched();
    const address = url.value?.trim();
    if (!address || url.invalid) {
      return Promise.resolve();
    }
    return this.run(async () => {
      const found = await this.acquisitions.readListing(address);
      if (!title.value.trim() && found.title) {
        title.setValue(found.title.slice(0, 300));
      }
      if (price.value === null && found.price !== null) {
        price.setValue(found.price);
        currency.setValue(found.currency!);
      }
    });
  }

  protected suggest(): Promise<void> {
    this.listings.markAllAsTouched();
    this.currencyMissing.set(!this.currency());
    if (this.listings.invalid || !this.listings.length || !this.currency()) {
      return Promise.resolve();
    }
    return this.run(async () =>
      this.estimate.set(await this.api.estimate(this.currency(), this.listingInputs())),
    );
  }

  protected useEstimate(estimate: Estimate): void {
    this.currency.set(estimate.amount.currency);
    this.form.controls.amount.setValue(estimate.amount.amount);
  }

  protected submit(): void {
    this.form.markAllAsTouched();
    this.listings.markAllAsTouched();
    this.problem.set(null);
    this.currencyMissing.set(!this.currency());
    if (this.comparing() && !this.listings.length) {
      this.problem.set(t('Add at least one listing, or choose another way of estimating.'));
      return;
    }
    if (this.form.invalid || !this.currency() || (this.comparing() && this.listings.invalid)) {
      return;
    }
    const value = this.form.getRawValue();
    this.saved.emit({
      ...value,
      amount: value.amount!,
      currency: this.currency(),
      listings: this.comparing() ? this.listingInputs() : [],
    });
  }

  private listingInputs(): MarketListingInput[] {
    return this.listings
      .getRawValue()
      .map((each) => ({ ...each, url: each.url?.trim() || null, price: each.price! }));
  }

  private async run(action: () => Promise<void>): Promise<void> {
    this.working.set(true);
    this.problem.set(null);
    this.estimate.set(null);
    try {
      await action();
    } catch (error) {
      this.problem.set(describeError(error));
    } finally {
      this.working.set(false);
    }
  }
}
