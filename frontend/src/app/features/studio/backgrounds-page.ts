import { httpResource } from '@angular/common/http';
import { Component, computed, inject, signal } from '@angular/core';
import { describeError } from '../../core/api/problem';
import { TranslatePipe } from '../../shared/i18n/i18n';
import { PICTURE_FILES } from '../media/media.api';
import { BackgroundCard } from './background-card';
import { Background, StudioApi } from './studio.api';

/** The photos of real places that cymbals are put in front of, and the logo. */
@Component({
  selector: 'cv-backgrounds-page',
  imports: [BackgroundCard, TranslatePipe],
  templateUrl: './backgrounds-page.html',
  styleUrl: './backgrounds-page.scss',
})
export class BackgroundsPage {
  private readonly api = inject(StudioApi);

  protected readonly accept = PICTURE_FILES;
  protected readonly describeError = describeError;
  protected readonly backgrounds = httpResource<Background[]>(() => '/api/studio/backgrounds');
  protected readonly logo = httpResource<{ picture: string | null }>(() => '/api/studio/logo');
  protected readonly busy = signal<'background' | 'logo' | null>(null);
  protected readonly problem = signal<{ part: 'background' | 'logo'; message: string } | null>(
    null,
  );

  /** Those in use first, otherwise as they were added. */
  protected readonly sorted = computed(() =>
    this.backgrounds.hasValue()
      ? [...this.backgrounds.value()].sort(
          (a, b) => Number(b.settings.enabled) - Number(a.settings.enabled),
        )
      : [],
  );

  protected add(input: HTMLInputElement): Promise<void> {
    return this.upload('background', input, async (file) => {
      const name = file.name.replace(/\.[^.]+$/, '').trim();
      await this.api.addBackground((name || file.name).slice(0, 80), file);
      this.backgrounds.reload();
    });
  }

  protected replaceLogo(input: HTMLInputElement): Promise<void> {
    return this.upload('logo', input, async (file) => {
      await this.api.replaceLogo(file);
      this.logo.reload();
    });
  }

  private async upload(
    part: 'background' | 'logo',
    input: HTMLInputElement,
    action: (file: File) => Promise<void>,
  ): Promise<void> {
    const file = input.files?.[0];
    input.value = '';
    if (!file) {
      return;
    }
    this.busy.set(part);
    this.problem.set(null);
    try {
      await action(file);
    } catch (error) {
      this.problem.set({ part, message: describeError(error) });
    }
    this.busy.set(null);
  }
}
