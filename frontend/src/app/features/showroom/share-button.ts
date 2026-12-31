import { Component, DOCUMENT, computed, inject, input, linkedSignal } from '@angular/core';
import { TranslatePipe } from '../../shared/i18n/i18n';
import { Exhibit, captionOf, nameOf } from './showroom.api';

/**
 * Hands the public address of one cymbal to the device, which knows where the visitor can send it.
 * Without that the address is copied, and without a clipboard it is shown to be copied by hand.
 */
@Component({
  selector: 'cv-share-button',
  imports: [TranslatePipe],
  template: `
    <button type="button" class="button" (click)="share()">
      <svg viewBox="0 0 24 24" aria-hidden="true">
        <path d="M12 15V3.5M7.5 8 12 3.5 16.5 8M5 12v8.5h14V12" />
      </svg>
      {{ 'Share' | t }}
    </button>
    <div class="outcome" role="status">
      @switch (outcome()) {
        @case ('COPIED') {
          {{ 'Link copied.' | t }}
        }
        @case ('BY_HAND') {
          <label class="field">
            {{ 'Copy this link' | t }}
            <input #field type="text" readonly [value]="address()" (focus)="field.select()" />
          </label>
        }
      }
    </div>
  `,
  styles: `
    /* The button stands in the row of its parent, and what came of it gets a row of its own. */
    :host {
      display: contents;
    }
    button {
      gap: 0.5rem;
      margin: 0;
    }
    svg {
      width: 1.2rem;
      fill: none;
      stroke: currentColor;
      stroke-width: 1.8;
      stroke-linecap: round;
      stroke-linejoin: round;
    }
    .outcome {
      order: 1;
      flex-basis: 100%;
      font-size: 0.875rem;

      &:empty {
        display: none;
      }
    }
    label {
      display: grid;
      gap: 0.3rem;
    }
    input {
      width: 100%;
      min-width: 0;
    }
  `,
})
export class ShareButton {
  private readonly document = inject(DOCUMENT);
  private asking = false;

  readonly exhibit = input.required<Exhibit>();

  /** Always the plain page of the cymbal, without the filters or the visit it was found with. */
  protected readonly address = computed(
    () => `${this.document.location.origin}/catalogo/${this.exhibit().id}`,
  );
  /** Another cymbal starts without the message of the one before. */
  protected readonly outcome = linkedSignal<string, 'COPIED' | 'BY_HAND' | null>({
    source: this.address,
    computation: () => null,
  });

  protected async share(): Promise<void> {
    const device = this.document.defaultView?.navigator;
    // Pressed again while the device is still asking where to.
    if (this.asking) {
      return;
    }
    const one = this.exhibit();
    const url = this.address();
    this.outcome.set(null);
    if (device && typeof device.share === 'function') {
      this.asking = true;
      try {
        // Nothing may be waited for before this: browsers allow it only right after the press.
        await device.share({
          title: nameOf(one),
          text: `${nameOf(one)} · ${captionOf(one)}`,
          url,
        });
        return;
      } catch (error) {
        if ((error as { name?: string } | null)?.name === 'AbortError') {
          return;
        }
      } finally {
        this.asking = false;
      }
    }
    const copied = await this.copy(device, url);
    // The visitor may have gone on to another cymbal meanwhile.
    if (url === this.address()) {
      this.outcome.set(copied ? 'COPIED' : 'BY_HAND');
    }
  }

  private async copy(device: Navigator | undefined, url: string): Promise<boolean> {
    if (!device?.clipboard) {
      return false;
    }
    try {
      await device.clipboard.writeText(url);
      return true;
    } catch {
      return false;
    }
  }
}
