import { Typed } from '../../shared/unsaved';
import { httpResource } from '@angular/common/http';
import {
  Component,
  DestroyRef,
  computed,
  inject,
  input,
  linkedSignal,
  output,
  signal,
} from '@angular/core';
import { describeError } from '../../core/api/problem';
import { TranslatePipe, t } from '../../shared/i18n/i18n';
import { options } from '../collection/collection.api';
import { PICTURE_FILES } from '../media/media.api';
import { arrange } from '../showroom/arrangement';
import { DisplayCase } from '../showroom/display-case';
import { LyingGift } from '../showroom/gifts.api';
import { Exhibit } from '../showroom/showroom.api';
import { FIGURES, Figure, GiftPlacement, drawnFigure } from './gift-figures';
import { GiftDetails, GiftsApi, OwnedGift, ownPicture } from './gifts.api';

const DAY = 86_400_000;

function fresh(): GiftDetails {
  const start = new Date();
  start.setSeconds(0, 0);
  return {
    name: '',
    description: null,
    note: null,
    figure: 'PICK',
    totalQuantity: 10,
    startsAt: start.toISOString(),
    endsAt: new Date(+start + 30 * DAY).toISOString(),
    holdHours: 48,
    placement: { displayCase: 1, column: 4, x: 0.5, size: 1, angle: 20 },
  };
}

/** For a field of the type datetime-local, in the time zone of the owner. */
function local(instant: string): string {
  const date = new Date(instant);
  return new Date(+date - date.getTimezoneOffset() * 60_000).toISOString().slice(0, 16);
}

/** Describes a gift, and shows at once where visitors will see it. */
@Component({
  selector: 'cv-gift-form',
  imports: [Typed, DisplayCase, TranslatePipe],
  templateUrl: './gift-form.html',
  styleUrl: './gift-form.scss',
})
export class GiftForm {
  private readonly api = inject(GiftsApi);

  /** Null for a new one. */
  readonly gift = input<OwnedGift | null>(null);
  readonly saved = output();
  readonly left = output();

  protected readonly figures = options(FIGURES);
  protected readonly accept = PICTURE_FILES;
  protected readonly local = local;
  protected readonly columns = [1, 2, 3, 4, 5, 6, 7, 8];

  protected readonly details = linkedSignal<GiftDetails>(() => this.gift()?.details ?? fresh());
  /** What is stored already. Null for a gift that is still new. */
  private readonly known = linkedSignal<{ id: string; version: number } | null>(() => this.gift());
  protected readonly file = signal<File | null>(null);
  private sent: File | null = null;
  private readonly filePreview = signal<string | null>(null);
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);

  private readonly exhibits = httpResource<Exhibit[]>(() => '/api/showroom/cymbals');
  /** Mixed, like visitors see it at first. Each of them sees the cymbals in another order. */
  protected readonly contents = computed(() =>
    arrange(this.exhibits.hasValue() ? this.exhibits.value() : [], 'MIXED', 0),
  );
  protected readonly preview = computed<LyingGift[]>(() => {
    const { figure, placement } = this.details();
    const gift = this.gift();
    const picture =
      drawnFigure(figure) ??
      this.filePreview() ??
      (gift?.hasPicture ? ownPicture(gift) : drawnFigure('PICK')!);
    return [{ id: 'preview', placement, picture }];
  });
  protected readonly pictureMissing = computed(
    () => this.details().figure === 'OWN' && !this.file() && !this.gift()?.hasPicture,
  );

  constructor() {
    inject(DestroyRef).onDestroy(() => this.showFile(null));
  }

  protected write(change: Partial<GiftDetails>): void {
    this.details.update((before) => ({ ...before, ...change }));
  }

  protected place(change: Partial<GiftPlacement>): void {
    this.write({ placement: { ...this.details().placement, ...change } });
  }

  protected look(figure: string): void {
    this.write({ figure: figure as Figure });
  }

  protected time(which: 'startsAt' | 'endsAt', value: string): void {
    if (value) {
      this.write({ [which]: new Date(value).toISOString() });
    }
  }

  protected choose(input: HTMLInputElement): void {
    const file = input.files?.[0];
    input.value = '';
    if (file) {
      this.showFile(file);
    }
  }

  private showFile(file: File | null): void {
    const before = this.filePreview();
    if (before) {
      URL.revokeObjectURL(before);
    }
    this.file.set(file);
    this.filePreview.set(file && URL.createObjectURL(file));
  }

  protected async save(): Promise<void> {
    if (this.pictureMissing()) {
      this.error.set(t('Choose a picture of the gift first.'));
      return;
    }
    this.busy.set(true);
    this.error.set(null);
    try {
      const known = this.known();
      const { id } = known ?? (await this.api.create(this.details()));
      let version = known?.version ?? 0;
      // Remembered after every step, so that another attempt goes on from there.
      this.known.set({ id, version });
      const file = this.file();
      if (this.details().figure === 'OWN' && file && file !== this.sent) {
        await this.api.uploadPicture(id, file);
        this.sent = file;
        this.known.set({ id, version: ++version });
      }
      if (known) {
        await this.api.edit(id, version, this.details());
      }
      this.saved.emit();
    } catch (error) {
      this.error.set(describeError(error));
    }
    this.busy.set(false);
  }
}
