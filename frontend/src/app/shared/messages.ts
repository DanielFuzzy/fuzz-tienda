import { Component, Injectable, inject, signal } from '@angular/core';

const SHOWN_MILLISECONDS = 5000;

/** Short news about what has just been done. It also survives a change of page. */
@Injectable({ providedIn: 'root' })
export class Messages {
  private readonly current = signal<string | null>(null);
  readonly text = this.current.asReadonly();
  private timer: ReturnType<typeof setTimeout> | undefined;

  /** Already translated. Errors don't belong here, because this goes away by itself. */
  say(text: string): void {
    clearTimeout(this.timer);
    this.current.set(text);
    this.timer = setTimeout(() => this.current.set(null), SHOWN_MILLISECONDS);
  }
}

/** Shows the messages. Once, at the root of the application. */
@Component({
  selector: 'cv-messages',
  template: `
    <div role="status">
      @if (messages.text(); as text) {
        <p>{{ text }}</p>
      }
    </div>
  `,
  styles: `
    div {
      position: fixed;
      inset: auto 1rem calc(1rem + env(safe-area-inset-bottom)) 1rem;
      z-index: 300;
      display: grid;
      justify-items: center;
      pointer-events: none;
    }
    p {
      max-width: 34rem;
      margin: 0;
      padding: 0.75rem 1.1rem;
      border: 1px solid var(--good);
      border-radius: var(--radius);
      background: var(--raised);
      box-shadow: 0 6px 24px rgb(0 0 0 / 0.5);
      overflow-wrap: anywhere;
    }
    /* Above the navigation, which is at the bottom there. */
    @media (max-width: 64rem) {
      div {
        bottom: calc(5rem + env(safe-area-inset-bottom));
      }
    }
    @media print {
      div {
        display: none;
      }
    }
  `,
})
export class MessageBar {
  protected readonly messages = inject(Messages);
}
