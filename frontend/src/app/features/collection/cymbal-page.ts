import { httpResource } from '@angular/common/http';
import { Component, computed, inject, input, signal } from '@angular/core';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { describeError } from '../../core/api/problem';
import { Disc } from '../../shared/disc';
import { CymbalAcquisition } from '../acquisitions/cymbal-acquisition';
import { CymbalMedia } from '../media/cymbal-media';
import { CymbalStudio } from '../studio/cymbal-studio';
import { MediaItem } from '../media/media.api';
import { CymbalLabel } from '../qr/cymbal-label';
import { SellButton } from '../sales/sell-button';
import { CymbalStorage } from '../storage/cymbal-storage';
import { CymbalDrawer } from '../storage/drawers/cymbal-drawer';
import { StorageUnit } from '../storage/storage.api';
import { CymbalValuation } from '../valuation/cymbal-valuation';
import {
  AssessmentFields,
  AssessmentGroup,
  assessmentGroup,
  assessmentInput,
} from './assessment-form';
import {
  ARCHIVE_REASONS,
  ArchiveReason,
  Assessment,
  CYMBAL_TYPES,
  CollectionApi,
  Cymbal,
  DEFECTS,
  GRADES,
  options,
} from './collection.api';
import { LocalDatePipe, LocalNumberPipe, TranslatePipe, t } from '../../shared/i18n/i18n';

@Component({
  selector: 'cv-cymbal-page',
  imports: [
    TranslatePipe,
    AssessmentFields,
    CymbalAcquisition,
    CymbalDrawer,
    CymbalLabel,
    CymbalMedia,
    CymbalStudio,
    CymbalStorage,
    CymbalValuation,
    LocalDatePipe,
    LocalNumberPipe,
    Disc,
    ReactiveFormsModule,
    RouterLink,
    SellButton,
  ],
  templateUrl: './cymbal-page.html',
  styleUrl: './cymbal-page.scss',
})
export class CymbalPage {
  private readonly api = inject(CollectionApi);

  readonly id = input.required<string>();

  protected readonly types = CYMBAL_TYPES;
  protected readonly grades = GRADES;
  protected readonly defects = DEFECTS;
  protected readonly reasons = ARCHIVE_REASONS;
  protected readonly reasonOptions = options(ARCHIVE_REASONS);
  protected readonly describeError = describeError;

  protected readonly cymbal = httpResource<Cymbal>(() => `/api/cymbals/${this.id()}`);
  protected readonly history = httpResource<Assessment[]>(
    () => `/api/cymbals/${this.id()}/condition-assessments`,
  );

  private readonly units = httpResource<StorageUnit[]>(() => '/api/storage/units');
  protected readonly hasStacks = computed(
    () => this.units.hasValue() && this.units.value().some((unit) => unit.stacks.length),
  );

  /** The new assessment being written, if any. */
  protected readonly draft = signal<AssessmentGroup | null>(null);
  protected readonly archiving = signal(false);
  protected readonly cover = signal<MediaItem | null>(null);
  protected readonly media = signal<MediaItem[] | null>(null);
  protected readonly reason = new FormControl<ArchiveReason>('SOLD', { nonNullable: true });
  protected readonly error = signal<string | null>(null);
  protected readonly busy = signal(false);

  protected readonly specifications = computed(() => {
    if (!this.cymbal.hasValue()) {
      return [];
    }
    const cymbal = this.cymbal.value();
    return [
      { label: t('Type'), value: CYMBAL_TYPES[cymbal.model.type] },
      { label: t('Diameter'), value: `${cymbal.model.diameterInches}″` },
      { label: t('Alloy'), value: cymbal.model.alloy },
      { label: t('Finish'), value: cymbal.finish },
      {
        label: t('Weight'),
        value:
          cymbal.weightGrams &&
          (cymbal.weightSource === 'MEASURED'
            ? t('{0} g, measured', cymbal.weightGrams)
            : t('{0} g, not measured', cymbal.weightGrams)),
      },
      { label: t('Production year'), value: cymbal.productionYear },
      { label: t('Serial number'), value: cymbal.serialNumber },
      { label: t('Logos and markings'), value: cymbal.markings },
    ].filter((row) => row.value);
  });

  protected startAssessment(): void {
    this.draft.set(assessmentGroup());
  }

  protected async saveAssessment(draft: AssessmentGroup): Promise<void> {
    draft.markAllAsTouched();
    if (draft.invalid) {
      return;
    }
    if (await this.run(() => this.api.assess(this.id(), assessmentInput(draft)))) {
      this.draft.set(null);
      this.history.reload();
    }
  }

  protected async archive(): Promise<void> {
    if (await this.run(() => this.api.archive(this.id(), this.reason.value))) {
      this.archiving.set(false);
      this.draft.set(null);
      this.cymbal.reload();
    }
  }

  protected async restore(): Promise<void> {
    if (await this.run(() => this.api.restore(this.id()))) {
      this.cymbal.reload();
    }
  }

  private async run(action: () => Promise<unknown>): Promise<boolean> {
    this.busy.set(true);
    this.error.set(null);
    try {
      await action();
      return true;
    } catch (error) {
      this.error.set(describeError(error));
      return false;
    } finally {
      this.busy.set(false);
    }
  }
}
