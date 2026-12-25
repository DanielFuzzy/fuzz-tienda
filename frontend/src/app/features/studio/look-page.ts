import { httpResource } from '@angular/common/http';
import { Component, inject, signal } from '@angular/core';
import { describeError } from '../../core/api/problem';
import { Phrase, TranslatePipe, text } from '../../shared/i18n/i18n';
import { PICTURE_FILES } from '../media/media.api';
import { LookPart, LookPartView, Placement, StudioApi } from './studio.api';

const PARTS: { part: LookPart; title: Phrase; hint: Phrase }[] = [
  {
    part: 'STRAIGHT',
    title: text('Background, straight on'),
    hint: text(
      'Photograph your studio with the stand but without a cymbal. For fronts and backs, and blurred for close-ups.',
    ),
  },
  {
    part: 'ANGLED',
    title: text('Background, at an angle'),
    hint: text(
      'The same studio from the side you usually take angled photos from. Without it, the straight one is used.',
    ),
  },
  {
    part: 'LOGO',
    title: text('Logo'),
    hint: text(
      'Appears on a white panel in the lower right corner. A PNG with a transparent or white background works best.',
    ),
  },
];
const SLIDERS: { key: keyof Placement; label: Phrase }[] = [
  { key: 'size', label: text('Size') },
  { key: 'x', label: text('Left or right') },
  { key: 'y', label: text('Up or down') },
];

/** The background and logo that all studio pictures share. */
@Component({
  selector: 'cv-look-page',
  imports: [TranslatePipe],
  templateUrl: './look-page.html',
  styleUrl: './look-page.scss',
})
export class LookPage {
  private readonly api = inject(StudioApi);

  protected readonly parts = PARTS;
  protected readonly sliders = SLIDERS;
  protected readonly accept = PICTURE_FILES;
  protected readonly describeError = describeError;
  protected readonly look = httpResource<LookPartView[]>(() => '/api/studio/look');
  /** Placements that were moved but not saved yet. */
  protected readonly moved = signal<Partial<Record<LookPart, Placement>>>({});
  protected readonly busy = signal<LookPart | null>(null);
  protected readonly problem = signal<{ part: LookPart; message: string } | null>(null);

  protected current(part: LookPart): LookPartView | undefined {
    return this.look.hasValue() ? this.look.value().find((each) => each.part === part) : undefined;
  }

  protected placement(part: LookPart): Placement | null {
    return this.moved()[part] ?? this.current(part)?.placement ?? null;
  }

  /** Keeps the whole cymbal inside the picture, whichever slider is moved. */
  protected move(part: LookPart, key: keyof Placement, percent: number): void {
    const next = { ...this.placement(part)!, [key]: percent / 100 };
    const half = next.size / 2;
    const inside = (value: number) => Math.min(1 - half, Math.max(half, value));
    this.moved.update((all) => ({
      ...all,
      [part]: { size: next.size, x: inside(next.x), y: inside(next.y) },
    }));
  }

  protected async replace(part: LookPart, input: HTMLInputElement): Promise<void> {
    const file = input.files?.[0];
    input.value = '';
    if (file) {
      await this.run(part, () => this.api.replaceLook(part, file));
    }
  }

  protected save(part: LookPart): Promise<void> {
    return this.run(part, async () => {
      await this.api.place(part, this.placement(part)!);
      this.reset(part);
    });
  }

  protected reset(part: LookPart): void {
    this.moved.update((all) => ({ ...all, [part]: undefined }));
  }

  private async run(part: LookPart, action: () => Promise<unknown>): Promise<void> {
    this.busy.set(part);
    this.problem.set(null);
    try {
      const saved = this.moved()[part];
      await action();
      // Shows the new place until the list has arrived.
      if (saved) {
        this.look.update((all) =>
          all?.map((each) => (each.part === part ? { ...each, placement: saved } : each)),
        );
      }
      this.look.reload();
    } catch (error) {
      this.problem.set({ part, message: describeError(error) });
    }
    this.busy.set(null);
  }
}
