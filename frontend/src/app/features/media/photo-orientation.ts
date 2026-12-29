import { Component, computed, inject, input, output, signal } from '@angular/core';
import { describeError } from '../../core/api/problem';
import { TranslatePipe } from '../../shared/i18n/i18n';
import { MediaApi, MediaItem } from './media.api';

/** Says whether a photo was turned, and lets the owner turn it by 180 degrees. */
@Component({
  selector: 'cv-photo-orientation',
  imports: [TranslatePipe],
  template: `
    @if (photo().orientation; as orientation) {
      <div class="orientation" [class.open]="open()">
        @if (photo().status === 'PROCESSING') {
          <span role="status">{{ 'preparing…' | t }}</span>
        } @else if (photo().status === 'READY') {
          @if (open()) {
            <span>{{ 'Is this photo the right way up?' | t }}</span>
          } @else if (orientation.turned) {
            <span>
              {{
                (orientation.status === 'AUTOMATIC'
                  ? 'Turned the right way up automatically. The original is unchanged.'
                  : 'Turned by you. The original is unchanged.'
                ) | t
              }}
            </span>
          }
          @if (open()) {
            <button
              type="button"
              class="text-button"
              [disabled]="busy()"
              [attr.aria-label]="'{0} is the right way up' | t: photo().fileName"
              (click)="turn(orientation.turned)"
            >
              {{ 'Yes, leave it' | t }}
            </button>
          }
          <button
            type="button"
            class="text-button"
            [disabled]="busy()"
            [attr.aria-label]="'Turn {0} by 180°' | t: photo().fileName"
            (click)="turn(!orientation.turned)"
          >
            {{ (orientation.turned ? 'Turn it back' : 'Turn it 180°') | t }}
          </button>
        }
        @if (error(); as message) {
          <span class="problem" role="alert">{{ message }}</span>
        }
      </div>
    }
  `,
  styles: `
    .orientation {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 0 0.75rem;
      color: var(--ink-muted);
      font-size: 0.9375rem;
    }
    .open {
      color: inherit;
    }
    .problem {
      color: var(--danger);
    }
  `,
})
export class PhotoOrientationControl {
  private readonly api = inject(MediaApi);

  readonly photo = input.required<MediaItem>();
  /** The photo has to be loaded again. */
  readonly changed = output<void>();

  protected readonly open = computed(() => this.photo().orientation?.status === 'UNCERTAIN');
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);

  protected async turn(turned: boolean): Promise<void> {
    this.busy.set(true);
    this.error.set(null);
    try {
      await this.api.orient(this.photo().id, this.photo().version, turned);
    } catch (error) {
      this.error.set(describeError(error));
    } finally {
      this.busy.set(false);
      this.changed.emit();
    }
  }
}
