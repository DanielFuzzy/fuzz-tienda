import { httpResource } from '@angular/common/http';
import { Component, computed, inject, input, output, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { describeError } from '../../core/api/problem';
import {
  Advice,
  CymbalStorage as StorageOfCymbal,
  StorageApi,
  StorageUnit,
  Suggestion,
  describePosition,
} from './storage.api';
import { FromServerPipe, LocalDatePipe, TranslatePipe, fromServer } from '../../shared/i18n/i18n';

/** A place that still has to be confirmed. */
type Target = Pick<
  Suggestion,
  'unitName' | 'stackId' | 'stackName' | 'position' | 'othersInStack' | 'unitVersion'
>;

/** Where one cymbal lies, where it could go, and where it has been. */
@Component({
  selector: 'cv-cymbal-storage',
  imports: [FromServerPipe, TranslatePipe, LocalDatePipe, RouterLink],
  templateUrl: './cymbal-storage.html',
  styleUrl: './cymbal-storage.scss',
})
export class CymbalStorage {
  private readonly api = inject(StorageApi);

  readonly cymbalId = input.required<string>();
  /** An archived cymbal can only be taken out. */
  readonly readOnly = input(false);

  /** Whether there are stacks at all. Without any, only a history is worth showing. */
  readonly offered = input(true);
  readonly changed = output<void>();

  protected readonly describeError = describeError;
  protected readonly describePosition = describePosition;

  protected reasonsOf(option: { reasons: string[] }): string {
    return option.reasons.map(fromServer).join(' ');
  }

  protected readonly storage = httpResource<StorageOfCymbal>(() => {
    // Archiving frees the place on the server, so a change of state needs a fresh answer.
    this.readOnly();
    return { url: `/api/cymbals/${this.cymbalId()}/storage` };
  });

  /** The drawers have a section of their own. */
  protected readonly stays = computed(() =>
    this.storage.hasValue() ? this.storage.value().history.filter((stay) => !stay.inDrawer) : [],
  );
  protected readonly shown = computed(() => this.offered() || this.stays().length > 0);

  protected readonly choosing = signal(false);
  protected readonly manual = signal(false);
  protected readonly advice = httpResource<Advice>(() =>
    this.choosing() ? `/api/cymbals/${this.cymbalId()}/storage/recommendation` : undefined,
  );
  protected readonly units = httpResource<StorageUnit[]>(() =>
    this.choosing() && this.manual() ? '/api/storage/units' : undefined,
  );

  protected readonly target = signal<Target | null>(null);
  protected readonly stackId = signal('');
  /** The chosen stack and the places in it, from top to bottom, for choosing by hand. */
  protected readonly places = computed<Target[]>(() => {
    if (!this.units.hasValue()) {
      return [];
    }
    for (const unit of this.units.value()) {
      const stack = unit.stacks.find((candidate) => candidate.id === this.stackId());
      if (stack) {
        const others = stack.cymbals.filter((c) => c.id !== this.cymbalId()).length;
        return Array.from({ length: others + 1 }, (_, index) => ({
          unitName: unit.name,
          stackId: stack.id,
          stackName: stack.name,
          position: others - index,
          othersInStack: others,
          unitVersion: unit.version,
        }));
      }
    }
    return [];
  });

  protected readonly error = signal<string | null>(null);
  protected readonly busy = signal(false);

  protected choose(): void {
    this.choosing.set(true);
  }

  protected chooseStack(id: string): void {
    this.stackId.set(id);
    this.target.set(this.places()[0] ?? null);
  }

  protected close(): void {
    this.choosing.set(false);
    this.manual.set(false);
    this.stackId.set('');
    this.target.set(null);
    this.error.set(null);
  }

  protected confirm(target: Target): Promise<void> {
    return this.run(() =>
      this.api.confirmMove(this.cymbalId(), target.stackId, target.position, target.unitVersion),
    );
  }

  protected takeOut(): Promise<void> {
    return this.run(() => this.api.confirmTakenOut(this.cymbalId()));
  }

  private async run(action: () => Promise<unknown>): Promise<void> {
    this.busy.set(true);
    this.error.set(null);
    try {
      await action();
      this.close();
      this.storage.reload();
      this.changed.emit();
    } catch (error) {
      this.error.set(describeError(error));
      // The stack may have changed, so the old suggestions must not be confirmed.
      this.target.set(null);
      this.stackId.set('');
      this.advice.reload();
      this.units.reload();
    } finally {
      this.busy.set(false);
    }
  }
}
