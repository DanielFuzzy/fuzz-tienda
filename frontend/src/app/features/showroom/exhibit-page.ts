import { httpResource } from '@angular/common/http';
import { Component, computed, effect, inject, input, linkedSignal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { describeError } from '../../core/api/problem';
import { Disc } from '../../shared/disc';
import { LocalDatePipe, LocalNumberPipe, TranslatePipe, t } from '../../shared/i18n/i18n';
import { formatMoney } from '../../shared/money';
import { CYMBAL_TYPES, DEFECTS, GRADES } from '../collection/collection.api';
import { AvailabilityBadge } from './availability-badge';
import { ContactButtons } from './contact-buttons';
import { ExhibitDetail, captionOf, nameOf, photoOf, priceOf, sideOf } from './showroom.api';
import { ShopCurrency, pricedIn } from './shop-currency';
import { ShopSounds } from './shop-sounds';
import { ShowroomVisit } from './wishes';

/** One cymbal for visitors. A side that was never photographed is simply not there. */
@Component({
  selector: 'cv-exhibit-page',
  imports: [
    AvailabilityBadge,
    ContactButtons,
    Disc,
    LocalDatePipe,
    LocalNumberPipe,
    RouterLink,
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
  protected readonly shown = computed(() =>
    this.detail.hasValue() ? pricedIn(this.detail.value().exhibit, this.currency.code()) : null,
  );
  protected readonly formatMoney = formatMoney;
  protected readonly pictures = computed(() => {
    if (!this.detail.hasValue()) {
      return [];
    }
    const { exhibit, photos, backCutOut } = this.detail.value();
    const side = (which: 'front' | 'back', label: string) => {
      const address = sideOf(exhibit.id, which);
      return { large: address, small: address, label };
    };
    return [
      ...(exhibit.cutOut ? [side('front', t('Front'))] : []),
      ...(backCutOut ? [side('back', t('place|Back'))] : []),
      ...photos.map((photo, i) => ({
        large: photoOf(exhibit.id, photo),
        small: photoOf(exhibit.id, photo, true),
        label: t('Photo {0}', i + 1),
      })),
    ];
  });
  protected readonly index = linkedSignal({ source: this.id, computation: () => 0 });
  protected readonly picture = computed(() => this.pictures().at(this.index()));

  constructor() {
    effect(() => {
      if (this.detail.hasValue()) {
        this.sounds.hold(this.detail.value().exhibit);
      }
    });
  }
}
