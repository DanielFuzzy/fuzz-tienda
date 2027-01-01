import { httpResource } from '@angular/common/http';
import { Component, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { describeError } from '../../core/api/problem';
import { CYMBAL_TYPES } from '../collection/collection.api';
import { StackForm } from './stack-form';
import { StackView } from './stack-view';
import {
  Stack,
  StackInput,
  StorageApi,
  StorageSummary,
  StorageUnit,
  UNIT_KINDS,
  UnitInput,
} from './storage.api';
import { UnitForm } from './unit-form';
import { Messages } from '../../shared/messages';
import { Questions } from '../../shared/questions';
import { LocalNumberPipe, TranslatePipe, t } from '../../shared/i18n/i18n';

const NEW = 'new';

/** Storage units other than the two drawers, with their stacks from bottom to top. */
@Component({
  selector: 'cv-storage-page',
  imports: [TranslatePipe, LocalNumberPipe, RouterLink, StackForm, StackView, UnitForm],
  templateUrl: './storage-page.html',
  styleUrl: './storage-page.scss',
})
export class StoragePage {
  private readonly api = inject(StorageApi);
  private readonly questions = inject(Questions);
  private readonly messages = inject(Messages);

  protected readonly describeError = describeError;
  protected readonly kinds = UNIT_KINDS;
  protected readonly units = httpResource<StorageUnit[]>(() => '/api/storage/units');
  protected readonly summary = httpResource<StorageSummary>(() => '/api/storage/summary');

  /** The open form: a unit id, a stack id, "new", or "new" followed by the unit id. */
  protected readonly editing = signal<string | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly busy = signal(false);

  protected newStackKey(unit: StorageUnit): string {
    return NEW + unit.id;
  }

  protected typesOf(stack: Stack): string {
    return stack.allowedTypes.map((type) => CYMBAL_TYPES[type]).join(', ');
  }

  protected edit(key: string | null): void {
    this.error.set(null);
    this.editing.set(key);
  }

  protected createUnit(input: UnitInput): Promise<void> {
    return this.run(() => this.api.createUnit(input, []));
  }

  protected changeUnit(unit: StorageUnit, input: UnitInput): Promise<void> {
    return this.run(() => this.api.changeUnit(unit.id, unit.version, input));
  }

  protected removeUnit(unit: StorageUnit): Promise<void> {
    return this.remove(unit.name, () => this.api.removeUnit(unit.id));
  }

  protected addStack(unit: StorageUnit, input: StackInput): Promise<void> {
    return this.run(() => this.api.addStack(unit.id, input));
  }

  protected changeStack(unit: StorageUnit, stack: Stack, input: StackInput): Promise<void> {
    return this.run(() => this.api.changeStack(unit.id, stack.id, unit.version, input));
  }

  protected removeStack(unit: StorageUnit, stack: Stack): Promise<void> {
    return this.remove(`${unit.name} · ${stack.name}`, () =>
      this.api.removeStack(unit.id, stack.id),
    );
  }

  protected move(unit: StorageUnit, stack: Stack, id: string, position: number): Promise<void> {
    return this.run(() => this.api.confirmMove(id, stack.id, position, unit.version));
  }

  private async remove(name: string, action: () => Promise<unknown>): Promise<void> {
    const sure = await this.questions.ask({
      title: t('Remove {0}?', name),
      detail: t('This can’t be undone.'),
      yes: t('Remove'),
      no: t('Keep it'),
      danger: true,
    });
    if (sure) {
      await this.run(async () => {
        await action();
        this.messages.say(t('{0} is removed.', name));
      });
    }
  }

  private async run(action: () => Promise<unknown>): Promise<void> {
    if (this.busy()) {
      return;
    }
    this.busy.set(true);
    this.error.set(null);
    try {
      await action();
      this.editing.set(null);
    } catch (error) {
      this.error.set(describeError(error));
    } finally {
      // Also after a failure: the picture may be outdated.
      this.units.reload();
      this.summary.reload();
      this.busy.set(false);
    }
  }
}
