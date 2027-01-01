import { HttpErrorResponse, httpResource } from '@angular/common/http';
import {
  Component,
  DestroyRef,
  computed,
  effect,
  inject,
  input,
  linkedSignal,
} from '@angular/core';
import { RouterLink } from '@angular/router';
import { describeError } from '../../core/api/problem';
import { LocalDatePipe, LocalNumberPipe, TranslatePipe, t } from '../../shared/i18n/i18n';
import { PageSubject } from '../../shared/i18n/page-titles';
import { formatMoney } from '../../shared/money';
import { CYMBAL_TYPES, DEFECTS, GRADES } from '../collection/collection.api';
import { AvailabilityBadge } from './availability-badge';
import { CartButton } from './cart-button';
import { ContactButtons } from './contact-buttons';
import { FavoriteButton } from './favorite-button';
import { OfferForm } from './offer-form';
import { Mode, PresentationCard } from './presentation-card';
import { ExhibitDetail, captionOf, inches, nameOf, photoOf, priceOf, sideOf } from './showroom.api';
import { ShareButton } from './share-button';
import { ShopCurrency, pricedIn } from './shop-currency';
import { ShopSounds } from './shop-sounds';
import { ShowroomVisit } from './wishes';

/** One cymbal for visitors. A side that was never photographed is simply not there. */
@Component({
  selector: 'cv-exhibit-page',
  imports: [
    AvailabilityBadge,
    CartButton,
    ContactButtons,
    FavoriteButton,
    LocalDatePipe,
    LocalNumberPipe,
    OfferForm,
    PresentationCard,
    RouterLink,
    ShareButton,
    TranslatePipe,
  ],
  templateUrl: './exhibit-page.html',
  styleUrl: './exhibit-page.scss',
})
export class ExhibitPage {
  private readonly currency = inject(ShopCurrency);
  private readonly sounds = inject(ShopSounds);
  readonly id = input.required<string>();
  protected readonly visit = inject(ShowroomVisit);

  protected readonly describeError = describeError;
  protected readonly priceOf = priceOf;
  protected readonly nameOf = nameOf;
  protected readonly captionOf = captionOf;
  protected readonly types = CYMBAL_TYPES;
  protected readonly grades = GRADES;
  protected readonly defects = DEFECTS;

  protected readonly detail = httpResource<ExhibitDetail>(
    () => `/api/showroom/cymbals/${this.id()}`,
  );
  /** A mistyped or old link. Trying again would not help. */
  protected readonly unknown = computed(() => {
    const problem = this.detail.error();
    return problem instanceof HttpErrorResponse && [400, 404].includes(problem.status);
  });
  protected readonly shown = computed(() =>
    this.detail.hasValue() ? pricedIn(this.detail.value().exhibit, this.currency.code()) : null,
  );
  protected readonly formatMoney = formatMoney;
  protected readonly pictures = computed(() => {
    if (!this.detail.hasValue()) {
      return [];
    }
    const { exhibit, photos, backCutOut, stage } = this.detail.value();
    const side = (which: 'front' | 'back', label: string) => {
      const address = sideOf(exhibit.id, which);
      return { large: address, small: address, label };
    };
    const back = backCutOut ? [side('back', t('place|Back'))] : [];
    const others = photos.map((photo, i) => ({
      large: photoOf(exhibit.id, photo),
      small: photoOf(exhibit.id, photo, true),
      label: t('Photo {0}', i + 1),
    }));
    // The front in a studio comes first and says more than the same front without one.
    return stage
      ? [...others, ...back]
      : [...(exhibit.cutOut ? [side('front', t('Front'))] : []), ...back, ...others];
  });
  protected readonly index = linkedSignal({ source: this.id, computation: () => 0 });
  /** Another cymbal starts with its photos. */
  protected readonly mode = linkedSignal<string, Mode>({
    source: this.id,
    computation: () => 'PHOTOS',
  });

  constructor() {
    const subject = inject(PageSubject);
    effect(() => {
      const one = this.detail.hasValue() ? this.detail.value().exhibit : null;
      subject.name.set(one && `${nameOf(one)} ${inches(one.diameterInches)}`);
    });
    inject(DestroyRef).onDestroy(() => subject.name.set(null));
    effect(() => {
      if (this.detail.hasValue()) {
        this.sounds.hold(this.detail.value().exhibit);
      }
    });
  }
}
