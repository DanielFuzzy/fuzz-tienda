import { Typed } from '../../shared/unsaved';
import { httpResource } from '@angular/common/http';
import {
  Component,
  OnInit,
  effect,
  inject,
  input,
  linkedSignal,
  output,
  signal,
} from '@angular/core';
import {
  AbstractControl,
  FormControl,
  FormGroup,
  ReactiveFormsModule,
  ValidatorFn,
  Validators,
} from '@angular/forms';
import { describeError } from '../../core/api/problem';
import { options } from '../collection/collection.api';
import {
  Acquisition,
  AcquisitionInput,
  AcquisitionsApi,
  Currencies,
  Listing,
  SOURCES,
  Source,
} from './acquisitions.api';
import { CurrencySelect } from './currency-select';
import { TranslatePipe } from '../../shared/i18n/i18n';

const today = () => new Date().toLocaleDateString('sv');
const notInFuture: ValidatorFn = (control: AbstractControl<string | null>) =>
  control.value && control.value > today() ? { future: true } : null;
const amount = () => new FormControl<number | null>(null, Validators.min(0));

/** Everything known about a purchase. The panel that shows the form does the saving. */
@Component({
  selector: 'cv-acquisition-form',
  imports: [Typed, TranslatePipe, CurrencySelect, ReactiveFormsModule],
  templateUrl: './acquisition-form.html',
  styleUrl: './acquisition-form.scss',
})
export class AcquisitionForm implements OnInit {
  private readonly api = inject(AcquisitionsApi);

  readonly acquisition = input<Acquisition>();
  readonly busy = input(false);
  /** Part of a larger page, which saves everything together through {@link read}. */
  readonly embedded = input(false);
  /** Values to put into the form. Everything else stays as it is. */
  readonly suggestion = input<Partial<AcquisitionInput>>();
  readonly saved = output<AcquisitionInput>();
  readonly cancelled = output<void>();

  protected readonly sources = options(SOURCES);
  protected readonly today = today();
  protected readonly currencies = httpResource<Currencies>(() => '/api/currencies');
  /**
   * Starts with the reporting currency, which is usually the right one. That arrives late, and must
   * not replace what was chosen in the meantime.
   */
  protected readonly currency = linkedSignal<string, string>({
    source: () =>
      this.acquisition()?.currency ??
      (this.currencies.hasValue() ? this.currencies.value().reporting : null) ??
      '',
    computation: (preset, previous) => previous?.value || preset,
  });
  protected readonly currencyMissing = signal(false);
  protected readonly reading = signal(false);
  protected readonly readProblem = signal<string | null>(null);
  protected readonly listing = signal<Listing | null>(null);

  protected readonly form = new FormGroup({
    source: new FormControl<Source>('PRIVATE_SELLER', { nonNullable: true }),
    sourceName: new FormControl<string | null>(null),
    acquiredOn: new FormControl<string | null>(null, notInFuture),
    price: amount(),
    shipping: amount(),
    feesAndTaxes: amount(),
    seller: new FormControl<string | null>(null),
    listingUrl: new FormControl<string | null>(null, Validators.pattern(/^\s*https?:\/\/\S+\s*$/i)),
    advertisedCondition: new FormControl<string | null>(null),
    notes: new FormControl<string | null>(null),
  });

  constructor() {
    effect(() => {
      const suggestion = this.suggestion();
      if (suggestion) {
        const { currency, ...others } = suggestion;
        this.form.patchValue(others);
        if (currency) {
          this.currency.set(currency);
        }
      }
    });
  }

  ngOnInit(): void {
    const acquisition = this.acquisition();
    if (acquisition) {
      this.form.patchValue(acquisition);
    }
  }

  protected invalid(name: keyof typeof this.form.controls): boolean {
    const control = this.form.controls[name];
    return control.touched && control.invalid;
  }

  /** Fills in what is still empty. What the owner has typed always stays. */
  protected async readPage(): Promise<void> {
    const url = this.form.controls.listingUrl;
    url.markAsTouched();
    if (!url.value?.trim() || url.invalid) {
      return;
    }
    this.reading.set(true);
    this.readProblem.set(null);
    this.listing.set(null);
    try {
      const listing = await this.api.readListing(url.value.trim());
      const { price, seller, advertisedCondition, source } = this.form.controls;
      if (source.pristine && !this.acquisition()) {
        source.setValue(listing.source);
      }
      if (price.value === null && listing.price !== null) {
        price.setValue(listing.price);
        this.currency.set(listing.currency!);
      }
      if (!seller.value) {
        seller.setValue(listing.seller);
      }
      if (!advertisedCondition.value) {
        advertisedCondition.setValue(listing.condition);
      }
      this.listing.set(listing);
    } catch (error) {
      this.readProblem.set(describeError(error));
    } finally {
      this.reading.set(false);
    }
  }

  /** What the form shows right now, valid or not. */
  current(): Partial<AcquisitionInput> {
    return { ...this.form.getRawValue(), currency: this.currency() || null };
  }

  /** Whether the owner has not entered anything for this value. */
  isEmpty(name: keyof AcquisitionInput): boolean {
    if (name === 'currency') {
      return this.form.controls.price.value === null;
    }
    const control = this.form.controls[name];
    return name === 'source' ? control.pristine : (control.value ?? '') === '';
  }

  protected submit(): void {
    const details = this.read();
    if (details) {
      this.saved.emit(details);
    }
  }

  /** What was entered, or null after marking what is wrong with it. */
  read(): AcquisitionInput | null {
    this.form.markAllAsTouched();
    const value = this.form.getRawValue();
    const other = value.source === 'OTHER';
    const hasAmount = [value.price, value.shipping, value.feesAndTaxes].some((v) => v !== null);
    this.currencyMissing.set(hasAmount && !this.currency());
    if (this.form.invalid || this.currencyMissing() || (other && !value.sourceName?.trim())) {
      return null;
    }
    return {
      ...value,
      sourceName: other ? value.sourceName : null,
      acquiredOn: value.acquiredOn || null,
      currency: hasAmount ? this.currency() : null,
    };
  }
}
