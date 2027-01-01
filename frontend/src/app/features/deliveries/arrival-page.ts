import { httpResource } from '@angular/common/http';
import { Typed } from '../../shared/unsaved';
import { Component, computed, inject, input, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { describeError } from '../../core/api/problem';
import { LocalDatePipe, TranslatePipe } from '../../shared/i18n/i18n';
import { Acquisition } from '../acquisitions/acquisitions.api';
import { AssessmentFields, assessmentGroup, assessmentInput } from '../collection/assessment-form';
import { Assessment, CollectionApi, Cymbal } from '../collection/collection.api';
import { CymbalMedia } from '../media/cymbal-media';
import { MediaItem } from '../media/media.api';
import { CymbalLabel } from '../qr/cymbal-label';
import { Listing } from '../sales/sales.api';
import { CymbalInDrawers } from '../storage/drawers/drawers.api';
import { DeliveriesApi } from './deliveries.api';

const localDay = (time: string) => new Date(time).toLocaleDateString('sv');

/**
 * Everything to do with a cymbal in the hand, on one page. Each step says by itself whether it is
 * done, so the owner can stop anywhere and come back.
 */
@Component({
  selector: 'cv-arrival-page',
  imports: [
    Typed,
    AssessmentFields,
    CymbalLabel,
    CymbalMedia,
    LocalDatePipe,
    RouterLink,
    TranslatePipe,
  ],
  templateUrl: './arrival-page.html',
  styleUrl: './arrival-page.scss',
})
export class ArrivalPage {
  private readonly api = inject(CollectionApi);
  private readonly deliveriesApi = inject(DeliveriesApi);
  private readonly router = inject(Router);

  readonly id = input.required<string>();

  protected readonly describeError = describeError;
  protected readonly cymbal = httpResource<Cymbal>(() => `/api/cymbals/${this.id()}`);
  private readonly history = httpResource<Assessment[]>(
    () => `/api/cymbals/${this.id()}/condition-assessments`,
  );
  private readonly purchases = httpResource<Acquisition[]>(
    () => `/api/cymbals/${this.id()}/acquisitions`,
  );
  private readonly drawer = httpResource<CymbalInDrawers>(() => `/api/cymbals/${this.id()}/drawer`);
  private readonly listings = httpResource<Listing[]>(() => '/api/listings');
  protected readonly media = signal<MediaItem[]>([]);

  protected readonly arrival = computed(() =>
    this.purchases.hasValue()
      ? this.purchases.value().find((each) => each.delivery?.arrivedOn)
      : undefined,
  );
  protected readonly arrivedOn = computed(() => this.arrival()?.delivery?.arrivedOn ?? null);
  protected readonly listing = computed(() =>
    this.listings.hasValue()
      ? this.listings
          .value()
          .find(
            (each) => each.cymbal.id === this.id() && !['SOLD', 'REMOVED'].includes(each.status),
          )
      : undefined,
  );

  /** What was there before the cymbal arrived came from the seller. */
  protected readonly done = computed(() => {
    const day = this.arrivedOn();
    return {
      photos: this.media().some(
        (each) => each.kind === 'PHOTO' && (!day || localDay(each.uploadedAt) >= day),
      ),
      weight: this.cymbal.hasValue() && this.cymbal.value().weightSource === 'MEASURED',
      condition:
        this.history.hasValue() &&
        this.history.value().some((each) => !day || each.assessedOn >= day),
      listing: this.listing()?.arrival.noteCurrent ?? true,
      place: this.drawer.hasValue() && this.drawer.value().place !== null,
    };
  });
  protected readonly left = computed(
    () => Object.values(this.done()).filter((finished) => !finished).length,
  );

  protected readonly assessment = signal(assessmentGroup());
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);

  protected weigh(grams: number): Promise<void> {
    return this.run(async () => {
      const { version, model, nickname, serialNumber, productionYear, finish, markings, notes } =
        this.cymbal.value()!;
      await this.api.update(this.id(), version, {
        modelId: model.id,
        nickname,
        serialNumber,
        weightGrams: grams,
        weightSource: 'MEASURED',
        productionYear,
        finish,
        markings,
        notes,
      });
      this.cymbal.reload();
    });
  }

  protected async assess(): Promise<void> {
    const group = this.assessment();
    group.markAllAsTouched();
    if (group.valid) {
      await this.run(async () => {
        await this.api.assess(this.id(), assessmentInput(group));
        this.assessment.set(assessmentGroup());
        this.history.reload();
      });
    }
  }

  protected notArrived(): Promise<void> {
    return this.run(async () => {
      await this.deliveriesApi.notArrived(this.arrival()!.id);
      await this.router.navigate(['/cymbals', this.id()]);
    });
  }

  private async run(action: () => Promise<unknown>): Promise<void> {
    this.busy.set(true);
    this.error.set(null);
    try {
      await action();
    } catch (error) {
      this.error.set(describeError(error));
    }
    this.busy.set(false);
  }
}
