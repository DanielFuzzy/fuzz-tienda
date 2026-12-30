import { httpResource } from '@angular/common/http';
import { Component, computed, inject, linkedSignal, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { describeError } from '../../core/api/problem';
import { TranslatePipe } from '../../shared/i18n/i18n';
import { CYMBAL_TYPES, CymbalType } from '../collection/collection.api';
import { soundName } from './sound-names';
import { Categories, CategoryUse, SoundsApi } from './sounds.api';

/** Where most sticks land, until the owner says otherwise. */
const USUAL = { x: 0.77, y: 0.69 };

/** What has to be recorded of each type of cymbal, and where the stick strikes on the page. */
@Component({
  selector: 'cv-sound-categories-page',
  imports: [RouterLink, TranslatePipe],
  templateUrl: './categories-page.html',
  styleUrl: './categories-page.scss',
})
export class CategoriesPage {
  private readonly api = inject(SoundsApi);

  protected readonly describeError = describeError;
  protected readonly types = CYMBAL_TYPES;
  protected readonly soundName = soundName;
  protected readonly all = httpResource<Categories>(() => '/api/sound-categories');
  protected readonly type = signal<CymbalType>('RIDE');
  protected readonly uses = linkedSignal<CategoryUse[]>(() =>
    this.all.hasValue()
      ? (this.all.value().uses.find((each) => each.type === this.type())?.uses ?? [])
      : [],
  );
  protected readonly unused = computed(() =>
    this.all.hasValue()
      ? this.all
          .value()
          .categories.filter((each) => !this.uses().some((use) => use.categoryId === each.id))
      : [],
  );
  protected readonly busy = signal(false);
  protected readonly saved = signal(false);
  protected readonly error = signal<string | null>(null);

  protected nameOf(id: string): string {
    const found = this.all.value()?.categories.find((each) => each.id === id);
    return found ? soundName(found) : '';
  }

  protected choose(type: string): void {
    this.type.set(type as CymbalType);
    this.saved.set(false);
  }

  protected change(index: number, change: Partial<CategoryUse>): void {
    this.uses.update((all) => all.map((use, i) => (i === index ? { ...use, ...change } : use)));
    this.saved.set(false);
  }

  protected move(index: number, by: number): void {
    const uses = [...this.uses()];
    uses.splice(index + by, 0, ...uses.splice(index, 1));
    this.uses.set(uses);
    this.saved.set(false);
  }

  protected add(categoryId: string): void {
    this.uses.update((all) => [...all, { categoryId, required: true, active: true, ...USUAL }]);
    this.saved.set(false);
  }

  protected strikes(index: number, wanted: boolean): void {
    this.change(index, wanted ? USUAL : { x: null, y: null });
  }

  /** In percent of the cymbal, as it is easier to read. */
  protected point(index: number, side: 'x' | 'y', percent: string): void {
    this.change(index, { [side]: Math.min(100, Math.max(0, +percent || 0)) / 100 });
  }

  protected percent(share: number): number {
    return Math.round(share * 100);
  }

  protected save(): Promise<void> {
    return this.run(async () => {
      await this.api.assign(this.type(), this.uses());
      this.all.reload();
      this.saved.set(true);
    });
  }

  protected create(field: HTMLInputElement): Promise<void> {
    return this.run(async () => {
      const label = field.value.trim();
      const { id } = await this.api.addCategory(label);
      field.value = '';
      const uses = [...this.uses(), { categoryId: id, required: true, active: true, ...USUAL }];
      // Known at once, so that what was changed but not saved stays.
      this.all.update((known) => ({
        ...known!,
        categories: [...known!.categories, { id, key: `CUSTOM_${id}`, label, builtIn: false }],
      }));
      this.uses.set(uses);
      this.saved.set(false);
    });
  }

  private async run(action: () => Promise<void>): Promise<void> {
    if (this.busy()) {
      return;
    }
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
