import { httpResource } from '@angular/common/http';
import { Component, computed, linkedSignal, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormControl, FormGroup, ReactiveFormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { debounceTime, map } from 'rxjs';
import { describeError } from '../../core/api/problem';
import { CYMBAL_TYPES, CymbalSummary, GRADES, Manufacturer, Page, options } from './collection.api';
import { CymbalList } from './cymbal-list';
import { ScanButton } from '../ingestion/scan-button';
import { TranslatePipe } from '../../shared/i18n/i18n';

const PAGE_SIZE = 24;

@Component({
  selector: 'cv-collection-page',
  imports: [TranslatePipe, CymbalList, ReactiveFormsModule, RouterLink, ScanButton],
  templateUrl: './collection-page.html',
  styleUrl: './collection-page.scss',
})
export class CollectionPage {
  protected readonly types = options(CYMBAL_TYPES);
  protected readonly grades = options(GRADES);
  protected readonly describeError = describeError;

  protected readonly filters = new FormGroup({
    q: new FormControl('', { nonNullable: true }),
    manufacturerId: new FormControl('', { nonNullable: true }),
    type: new FormControl('', { nonNullable: true }),
    grade: new FormControl('', { nonNullable: true }),
    minDiameter: new FormControl<number | null>(null),
    maxDiameter: new FormControl<number | null>(null),
    status: new FormControl('IN_COLLECTION', { nonNullable: true }),
    sort: new FormControl('NEWEST', { nonNullable: true }),
  });

  private readonly criteria = toSignal(
    this.filters.valueChanges.pipe(
      debounceTime(250),
      map(() => this.filters.getRawValue()),
    ),
    { initialValue: this.filters.getRawValue() },
  );

  /** Goes back to the first page whenever the criteria change. */
  protected readonly page = linkedSignal({ source: this.criteria, computation: () => 0 });

  protected readonly filtered = computed(() => {
    const { q, manufacturerId, type, grade, minDiameter, maxDiameter, status } = this.criteria();
    return (
      !!(q || manufacturerId || type || grade) ||
      minDiameter !== null ||
      maxDiameter !== null ||
      status !== 'IN_COLLECTION'
    );
  });

  protected readonly manufacturers = httpResource<Manufacturer[]>(() => '/api/manufacturers', {
    defaultValue: [],
  });

  protected readonly results = httpResource<Page<CymbalSummary>>(() => ({
    url: '/api/cymbals',
    params: {
      ...Object.fromEntries(
        Object.entries(this.criteria()).filter(
          (entry): entry is [string, string | number] => entry[1] !== '' && entry[1] !== null,
        ),
      ),
      page: this.page(),
      size: PAGE_SIZE,
    },
  }));

  /** Keeps the previous results on screen while the next ones load. */
  protected readonly shown = linkedSignal<
    Page<CymbalSummary> | undefined,
    Page<CymbalSummary> | undefined
  >({
    source: () => (this.results.hasValue() ? this.results.value() : undefined),
    computation: (next, previous) => next ?? previous?.value,
  });

  protected readonly pageCount = computed(() => Math.ceil((this.shown()?.total ?? 0) / PAGE_SIZE));
  protected readonly filtersOpen = signal(false);

  protected clear(): void {
    this.filters.reset();
  }
}
