import { Component, computed, inject, input, linkedSignal, output, signal } from '@angular/core';
import { describeError } from '../../core/api/problem';
import { Phrase, TranslatePipe, text } from '../../shared/i18n/i18n';
import {
  Background,
  BackgroundSettings,
  LIGHT_NAMES,
  Light,
  PROFILE_NAMES,
  Placement,
  Profile,
  StudioApi,
  StudioView,
  VIEW_NAMES,
  Variation,
} from './studio.api';

const PLACES: { key: keyof Placement; label: Phrase }[] = [
  { key: 'size', label: text('Size') },
  { key: 'x', label: text('Left or right') },
  { key: 'y', label: text('Up or down') },
];
/** The limits are those of the server. Shares are shown as percentages. */
const DIFFERENCES: { key: keyof Variation; label: Phrase; most: number; unit: '%' | '°' }[] = [
  { key: 'across', label: text('To the sides'), most: 5, unit: '%' },
  { key: 'down', label: text('Up and down'), most: 5, unit: '%' },
  { key: 'framing', label: text('Framing'), most: 10, unit: '%' },
  { key: 'scale', label: text('Size'), most: 2, unit: '%' },
  { key: 'rotation', label: text('Turning'), most: 3, unit: '°' },
];

/** Shows one background with the place of a cymbal, and lets the owner set it up. */
@Component({
  selector: 'cv-background-card',
  imports: [TranslatePipe],
  templateUrl: './background-card.html',
  styleUrl: './background-card.scss',
})
export class BackgroundCard {
  private readonly api = inject(StudioApi);

  readonly background = input.required<Background>();
  readonly changed = output<void>();

  protected readonly profiles = Object.keys(PROFILE_NAMES) as Profile[];
  protected readonly profileNames = PROFILE_NAMES;
  protected readonly views: StudioView[] = ['FRONT', 'ISOMETRIC', 'BACK'];
  protected readonly viewNames = VIEW_NAMES;
  protected readonly lights = Object.keys(LIGHT_NAMES) as Light[];
  protected readonly lightNames = LIGHT_NAMES;
  protected readonly places = PLACES;
  protected readonly differences = DIFFERENCES;

  /** What the owner has changed but not saved yet. */
  protected readonly draft = linkedSignal<BackgroundSettings>(() => this.background().settings);
  protected readonly dirty = computed(() => this.draft() !== this.background().settings);
  /** Another diameter to compare with, in inches. */
  protected readonly compared = signal(14);
  protected readonly comparedSize = computed(() => {
    const { placement, referenceInches } = this.draft();
    return referenceInches ? (placement.size * this.compared()) / referenceInches : null;
  });
  protected readonly busy = signal(false);
  protected readonly problem = signal<string | null>(null);

  protected set(change: Partial<BackgroundSettings>): void {
    this.draft.update((all) => ({ ...all, ...change }));
  }

  protected toggle<T>(list: T[], value: T): T[] {
    return list.includes(value) ? list.filter((each) => each !== value) : [...list, value];
  }

  /** Keeps the whole cymbal inside the picture, whichever slider is moved. */
  protected move(key: keyof Placement, percent: number): void {
    const next = { ...this.draft().placement, [key]: percent / 100 };
    const half = next.size / 2;
    const inside = (value: number) => Math.min(1 - half, Math.max(half, value));
    this.set({ placement: { size: next.size, x: inside(next.x), y: inside(next.y) } });
  }

  protected vary(key: keyof Variation, value: number, unit: '%' | '°'): void {
    const variation = { ...this.draft().variation, [key]: unit === '%' ? value / 100 : value };
    this.set({ variation });
  }

  protected shown(key: keyof Variation, unit: '%' | '°'): number {
    const value = this.draft().variation[key];
    return Math.round((unit === '%' ? value * 100 : value) * 10) / 10;
  }

  protected save(change: Partial<BackgroundSettings> = {}): Promise<void> {
    return this.run({ ...this.draft(), ...change });
  }

  protected reset(): void {
    this.draft.set(this.background().settings);
    this.problem.set(null);
  }

  private async run(settings: BackgroundSettings): Promise<void> {
    this.busy.set(true);
    this.problem.set(null);
    try {
      await this.api.changeBackground(this.background().id, settings);
      this.draft.set(settings);
      this.changed.emit();
    } catch (error) {
      this.problem.set(describeError(error));
    }
    this.busy.set(false);
  }
}
