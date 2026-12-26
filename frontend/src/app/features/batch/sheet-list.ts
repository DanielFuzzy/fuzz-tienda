import { httpResource } from '@angular/common/http';
import { Component, computed, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { FromServerPipe, TranslatePipe } from '../../shared/i18n/i18n';
import {
  Batch,
  BatchDraft,
  IntakeCover,
  isChecked,
  isDiscarded,
  isRegistered,
  needsChecking,
} from '../ingestion/batch.api';
import { describeWeight } from '../storage/drawers/drawers.api';

/** The cymbals of a batch, and which of them still have to be checked. */
@Component({
  selector: 'cv-sheet-list',
  imports: [FromServerPipe, RouterLink, TranslatePipe],
  template: `
    <ol class="steps">
      <li>{{ 'Sort the photos' | t }}</li>
      <li class="current">{{ 'Check each cymbal' | t }}</li>
      <li>{{ 'See their places and register' | t }}</li>
    </ol>
    <ul class="sheets">
      @for (draft of drafts(); track draft.id) {
        <li>
          @if (photos().get(draft.id); as photo) {
            <img [src]="photo" alt="" />
          } @else {
            <span class="blank" aria-hidden="true"></span>
          }
          <div class="text">
            <strong>{{ draft.name ?? ('Cymbal {0}' | t: $index + 1) }}</strong>
            @if (draft.sheet; as sheet) {
              <span class="muted">{{ describeWeight(sheet) }}</span>
            }
            @if (draft.failure) {
              <span class="problem">{{ draft.failure | fromServer }}</span>
            }
            <span class="state" [class.done]="isChecked(draft) || isRegistered(draft)">
              @if (isRegistered(draft)) {
                ✓ {{ 'Registered' | t }}
              } @else if (isChecked(draft)) {
                ✓ {{ 'Checked' | t }}
              } @else if (draft.status === 'ANALYZING') {
                {{ 'Its photos are being read…' | t }}
              } @else if (draft.changedSince) {
                {{ 'Changed since you checked it' | t }}
              } @else {
                {{ 'Not checked yet' | t }}
              }
            </span>
          </div>
          @if (isRegistered(draft)) {
            <a class="button" [routerLink]="['/cymbals', draft.cymbalId]">{{ 'Open' | t }}</a>
          } @else {
            <a
              class="button"
              [class.primary]="draft === next()"
              [routerLink]="['/bulk', batch().id, 'sheet', draft.id]"
              >{{ isChecked(draft) ? ('Change' | t) : ('Check' | t) }}</a
            >
          }
        </li>
      }
    </ul>
    @if (someReady()) {
      <a class="button" [class.primary]="!next()" [routerLink]="['/bulk', batch().id, 'review']">{{
        'See their places and register' | t
      }}</a>
    }
  `,
  styleUrl: './sheet-list.scss',
})
export class SheetList {
  readonly batch = input.required<Batch>();

  protected readonly describeWeight = describeWeight;
  protected readonly isChecked = isChecked;
  protected readonly isRegistered = isRegistered;

  protected readonly drafts = computed(() =>
    this.batch().drafts.filter((each) => !isDiscarded(each)),
  );
  protected readonly next = computed<BatchDraft | null>(
    () => this.drafts().find(needsChecking) ?? null,
  );
  protected readonly someReady = computed(() =>
    this.drafts().some((each) => isChecked(each) || isRegistered(each)),
  );
  private readonly ids = computed(() =>
    this.drafts()
      .map((each) => each.id)
      .join(','),
  );
  private readonly covers = httpResource<IntakeCover[]>(() =>
    this.ids() ? `/api/ingestions/covers?ids=${this.ids()}` : undefined,
  );
  protected readonly photos = computed(
    () =>
      new Map(
        (this.covers.hasValue() ? this.covers.value() : []).map((each) => [
          each.intakeId,
          each.thumbnail,
        ]),
      ),
  );
}
