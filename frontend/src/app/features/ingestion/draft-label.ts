import { httpResource } from '@angular/common/http';
import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { RouterLink } from '@angular/router';
import { describeError } from '../../core/api/problem';
import { Phrase, TranslatePipe, t } from '../../shared/i18n/i18n';
import { MediaItem } from '../media/media.api';
import { QrApi } from '../qr/qr.api';
import { QrScanner } from '../qr/qr-scanner';
import { CodeStatus, DraftCodes, FoundCode, IngestionApi, LabelChoice } from './ingestion.api';

const STATUS: Record<CodeStatus, Phrase> = {
  NEW: 'New label, not in the vault yet',
  AVAILABLE: 'Free label of the vault',
  ASSIGNED: 'Already identifies another cymbal',
  LOST: 'You marked this label as lost',
  RETIRED: 'This label is retired and cannot be used again',
  NOT_ISSUED: 'It has the address of this vault, but the vault never made it',
};
const isUsable = (code: FoundCode) => code.status === 'NEW' || code.status === 'AVAILABLE';

/**
 * The QR label of a cymbal that is not registered yet, as it was found in the photos. It is assigned
 * together with the registration, so nobody has to scan it again. Whatever is not clear is left to
 * the owner.
 */
@Component({
  selector: 'cv-draft-label',
  imports: [QrScanner, RouterLink, TranslatePipe],
  template: `
    <section aria-labelledby="label-heading">
      <h3 id="label-heading">{{ 'QR label' | t }}</h3>
      @if (error(); as message) {
        <p class="notice error" role="alert">{{ message }}</p>
      }
      @if (scanning()) {
        <cv-qr-scanner (scanned)="look($event)" (cancelled)="scanning.set(false)" />
      } @else if (without()) {
        <p>
          {{ 'It will be registered without a label.' | t }}
          <button type="button" class="text-button" (click)="without.set(false)">
            {{ 'Use a label after all' | t }}
          </button>
        </p>
      } @else {
        @if (searching()) {
          <p class="muted" role="status">{{ 'Looking for a QR code in the photos…' | t }}</p>
        } @else if (codes.error() && !held()) {
          <p class="notice error" role="alert">
            {{ describeError(codes.error()) }}
            <button type="button" class="text-button" (click)="reload()">
              {{ 'Try again' | t }}
            </button>
          </p>
        } @else if (!candidates().length) {
          <p class="muted">
            {{
              'No QR code was found in the photos. You can register the cymbal without one, or scan its label here.'
                | t
            }}
          </p>
        }
        @if (candidates().length > 1) {
          <p class="doubt">
            {{ 'There are several QR codes. Which one belongs to this cymbal?' | t }}
          </p>
        }
        @for (code of candidates(); track code.payload) {
          <div class="code" [class.chosen]="code === chosen()">
            @for (photo of photosOf(code); track photo.id) {
              @if (photo.links.thumbnail; as source) {
                <img [src]="source" [alt]="'Found in {0}' | t: photo.fileName" />
              }
            }
            <div>
              @if (candidates().length > 1) {
                <label>
                  <input
                    type="radio"
                    [name]="'label-' + draft()"
                    [checked]="code === chosen()"
                    (change)="pick(code)"
                  />
                  <strong class="payload">{{ code.payload }}</strong>
                </label>
              } @else {
                <strong class="payload">{{ code.payload }}</strong>
              }
              <span class="status" [class.bad]="!usable(code)">
                {{ status[code.status] | t }}
                @if (code.cymbalId) {
                  <a [routerLink]="['/cymbals', code.cymbalId]" target="_blank">{{
                    code.cymbalName ?? ('Open its page' | t)
                  }}</a>
                }
              </span>
              <small>{{ sourceOf(code) }}</small>
            </div>
          </div>
        }
        @if (chosen(); as code) {
          @switch (code.status) {
            @case ('ASSIGNED') {
              <p class="muted">
                {{
                  'A label identifies one cymbal. If it is not on the other one any more, remove it there first, then check again.'
                    | t
                }}
              </p>
            }
            @case ('LOST') {
              <button type="button" class="button" [disabled]="busy()" (click)="found(code)">
                {{ 'Found it' | t }}
              </button>
            }
          }
          @if (doubt(); as reason) {
            <p class="doubt">{{ reason }}</p>
            <button type="button" class="button" (click)="checked.set(code.payload)">
              {{ 'Yes, this QR belongs to this cymbal' | t }}
            </button>
          } @else if (usable(code)) {
            <p class="ready" role="status">✓ {{ 'Will be assigned on registration' | t }}</p>
          }
        }
        <div class="more">
          <button type="button" class="text-button" [disabled]="busy()" (click)="scan()">
            {{ (candidates().length ? 'Scan another label' : 'Scan its label') | t }}
          </button>
          @if (undecided() && !busy()) {
            @if (candidates().length) {
              <button type="button" class="text-button" (click)="reload()">
                {{ 'Check again' | t }}
              </button>
            }
            <button type="button" class="text-button" (click)="without.set(true)">
              {{ 'Register without a label' | t }}
            </button>
          } @else if (candidates().length) {
            <button type="button" class="text-button" (click)="without.set(true)">
              {{ "Don't use this label" | t }}
            </button>
          }
        </div>
      }
    </section>
  `,
  styles: `
    section {
      margin: 1rem 0;
    }
    h3 {
      margin: 0 0 0.5rem;
    }
    p {
      margin: 0.5rem 0;
    }
    .code {
      display: flex;
      flex-wrap: wrap;
      gap: 0.75rem;
      padding: 0.6rem;
      margin-bottom: 0.5rem;
      border: 1px solid var(--line);
      border-radius: var(--radius);
    }
    .chosen {
      border-color: var(--bronze-bright);
    }
    img {
      width: 3.75rem;
      height: 3.75rem;
      border-radius: var(--radius);
      object-fit: cover;
    }
    .payload {
      overflow-wrap: anywhere;
    }
    .status,
    small {
      display: block;
    }
    small {
      color: var(--ink-muted);
    }
    .bad,
    .doubt {
      font-weight: 600;
    }
    .ready {
      color: var(--good);
    }
    .more {
      display: flex;
      flex-wrap: wrap;
      gap: 0.25rem 1rem;
    }
  `,
})
export class DraftLabel {
  private readonly api = inject(IngestionApi);
  private readonly labels = inject(QrApi);

  readonly draft = input.required<string>();
  readonly photos = input.required<MediaItem[]>();
  /** What the other drafts are called on this page, by their ids. */
  readonly others = input<ReadonlyMap<string, string>>(new Map());

  protected readonly status = STATUS;
  protected readonly usable = isUsable;
  protected readonly describeError = describeError;

  protected readonly codes = httpResource<DraftCodes>(
    () => `/api/ingestions/${this.draft()}/labels`,
  );
  private readonly inPhotos = computed(() => (this.codes.hasValue() ? this.codes.value() : null));
  protected readonly searching = computed(
    () => !this.codes.error() && (this.inPhotos()?.searching ?? true),
  );
  /** Held in front of the camera, which says more than any photo. */
  protected readonly held = signal<FoundCode | null>(null);
  protected readonly candidates = computed(() => {
    const held = this.held();
    return held ? [held] : (this.inPhotos()?.found ?? []);
  });
  private readonly picked = signal<string | null>(null);
  /** The code that the owner said belongs here although that is not clear. */
  protected readonly checked = signal<string | null>(null);
  protected readonly without = signal(false);
  protected readonly scanning = signal(false);
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);

  /** One of several is never chosen by the vault. */
  protected readonly chosen = computed(() => {
    const all = this.candidates();
    return all.length === 1 ? all[0] : (all.find((each) => each.payload === this.picked()) ?? null);
  });

  /** Why it may belong to another cymbal, until the owner has said that it doesn't. */
  protected readonly doubt = computed(() => {
    const code = this.chosen();
    if (!code || !isUsable(code) || this.held() || this.checked() === code.payload) {
      return null;
    }
    if (code.alsoIn.length) {
      const names = code.alsoIn.map((id) => this.others().get(id) ?? t('another draft'));
      return t('The same QR code is also in the photos of {0}.', [...new Set(names)].join(', '));
    }
    return code.unsure
      ? t('It is not certain that all of these photos show the same cymbal. Look at the photo.')
      : null;
  });

  /** What the owner still has to decide before the cymbal can be registered. */
  readonly undecided = computed<Phrase | null>(() => {
    if (this.without()) {
      return null;
    }
    if (this.scanning() || this.busy()) {
      return 'Finish scanning the label first.';
    }
    // The server asks again if there is a code that could not be shown here.
    if (this.codes.error() && !this.held()) {
      return null;
    }
    if (this.searching() && !this.held()) {
      return 'Wait until the photos have been searched for a QR code.';
    }
    const code = this.chosen();
    if (!code) {
      return this.candidates().length ? 'Choose the QR code of this cymbal.' : null;
    }
    if (!isUsable(code)) {
      return 'This QR label can’t be used. Decide how to go on.';
    }
    return this.doubt() ? 'Confirm that the QR code belongs to this cymbal.' : null;
  });

  /** Null when there is nothing to say about a label. */
  readonly choice = computed<LabelChoice | null>(() => {
    if (this.without()) {
      return { payload: null, scanned: false, checked: false };
    }
    const code = this.chosen();
    return code && !this.undecided()
      ? {
          payload: code.payload,
          scanned: this.held() !== null,
          checked: this.checked() === code.payload || this.candidates().length > 1,
        }
      : null;
  });

  constructor() {
    let known: string | null = null;
    effect(() => {
      // New links to the same photos are no reason to look again.
      const photos = this.photos()
        .map((each) => `${each.id} ${each.status}`)
        .join();
      if (known !== null && known !== photos) {
        untracked(() => this.codes.reload());
      }
      known = photos;
    });
  }

  /** Something may have happened to the label since. */
  reload(): void {
    this.codes.reload();
    const held = this.held();
    if (held) {
      void this.look(held.payload);
    }
  }

  protected photosOf(code: FoundCode): MediaItem[] {
    return this.photos().filter((each) => code.photos.includes(each.id));
  }

  protected sourceOf(code: FoundCode): string {
    const names = this.photosOf(code).map((each) => each.fileName);
    return names.length ? t('Found in {0}', names.join(', ')) : t('Scanned by you');
  }

  protected pick(code: FoundCode): void {
    this.picked.set(code.payload);
    this.checked.set(null);
  }

  protected scan(): void {
    this.error.set(null);
    this.scanning.set(true);
  }

  protected look(payload: string): Promise<void> {
    this.scanning.set(false);
    return this.run(async () => this.held.set(await this.api.look(this.draft(), payload)));
  }

  protected found(code: FoundCode): Promise<void> {
    return this.run(async () => {
      await this.labels.act(code.labelId!, 'found');
      if (this.held()) {
        this.held.set(await this.api.look(this.draft(), code.payload));
      }
      this.codes.reload();
    });
  }

  private async run(action: () => Promise<unknown>): Promise<void> {
    this.busy.set(true);
    this.error.set(null);
    try {
      await action();
    } catch (error) {
      this.error.set(describeError(error));
    } finally {
      this.busy.set(false);
    }
  }
}
