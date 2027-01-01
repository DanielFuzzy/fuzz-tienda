import { httpResource } from '@angular/common/http';
import { Component, DOCUMENT, computed, inject, input, linkedSignal } from '@angular/core';
import { TranslatePipe, t } from '../../shared/i18n/i18n';
import { GIFTS, Gift } from './gifts.api';
import { Exhibit, ShopContact, inches, nameOf } from './showroom.api';

/**
 * Writes to the shop about one cymbal, or about all in a cart. Nothing is sent from here: the
 * visitor does that.
 */
@Component({
  selector: 'cv-contact-buttons',
  imports: [TranslatePipe],
  template: `
    @if (links(); as to) {
      <section [attr.aria-label]="heading()">
        <h2>{{ heading() }}</h2>
        <div class="actions">
          @if (to.whatsapp) {
            <a class="button whatsapp" [href]="to.whatsapp" target="_blank" rel="noopener">
              WhatsApp
            </a>
          }
          @if (to.messenger) {
            <a class="button messenger" [href]="to.messenger" target="_blank" rel="noopener">
              Messenger
            </a>
          }
        </div>
        @if (to.messenger) {
          <p class="muted">
            {{ 'If Messenger opens without a message, copy it here and paste it there.' | t }}
            <button type="button" class="text-button" (click)="copy()">
              {{ 'Copy the message' | t }}
            </button>
            <span role="status">
              @switch (copied()) {
                @case (true) {
                  {{ 'Copied.' | t }}
                }
                @case (false) {
                  {{ message() }}
                }
              }
            </span>
          </p>
        }
      </section>
    }
  `,
  styles: `
    section {
      margin: 1.5rem 0 0;
      padding: 1.1rem 1.25rem;
      border: 1px solid var(--line);
      border-radius: 12px;
      background: var(--surface);
    }
    .actions {
      margin-top: 0.75rem;
    }
    .button {
      flex: 1 1 9rem;
      min-height: 3.25rem;
      border-color: transparent;
    }
    /* Dark enough for white letters. */
    .whatsapp {
      background: #0b7a43;
      color: #fff;
    }
    .messenger {
      background: #0a5fd0;
      color: #fff;
    }
    p {
      margin: 0.75rem 0 0;
      font-size: 0.875rem;
    }
  `,
})
export class ContactButtons {
  private readonly document = inject(DOCUMENT);

  readonly exhibits = input.required<Exhibit[]>();
  readonly heading = input.required<string>();

  private readonly contact = httpResource<ShopContact>(() => '/api/showroom/contact');
  private readonly gifts = httpResource<Gift[]>(() => GIFTS);
  /** What the visitor has found in the cases, so that the shop knows. */
  private readonly codes = computed(() =>
    (this.gifts.hasValue() ? this.gifts.value() : []).flatMap((each) => each.claim?.code ?? []),
  );
  protected readonly message = computed(() => {
    const all = this.exhibits();
    const linkTo = (one: Exhibit) => `${this.document.location.origin}/catalogo/${one.id}`;
    const address =
      all.length === 1
        ? `${t(
            "Hi, I'm interested in the cymbal {0}, {1}. Could you tell me more?",
            nameOf(all[0]),
            inches(all[0].diameterInches),
          )} ${linkTo(all[0])}`
        : [
            t("Hi, I'm interested in these cymbals. Could you tell me more?"),
            ...all.map((one) => `${nameOf(one)}, ${inches(one.diameterInches)}: ${linkTo(one)}`),
          ].join('\n');
    const codes = this.codes();
    return codes.length
      ? `${address}${all.length === 1 ? ' ' : '\n'}${t('My gift code: {0}', codes.join(', '))}`
      : address;
  });
  /** Null when the owner has set neither, or when it can't be bought any more. */
  protected readonly links = computed(() => {
    const to = this.contact.hasValue() ? this.contact.value() : null;
    if (
      !(to?.whatsapp || to?.messenger) ||
      this.exhibits().every((one) => one.availability === 'SOLD')
    ) {
      return null;
    }
    const text = encodeURIComponent(this.message());
    return {
      whatsapp: to.whatsapp && `https://wa.me/${to.whatsapp}?text=${text}`,
      messenger: to.messenger && `https://m.me/${to.messenger}?text=${text}`,
    };
  });
  /** False when the browser doesn't allow it. The message is then shown to be selected. */
  protected readonly copied = linkedSignal<string, boolean | null>({
    source: this.message,
    computation: () => null,
  });

  protected async copy(): Promise<void> {
    try {
      await navigator.clipboard.writeText(this.message());
      this.copied.set(true);
    } catch {
      this.copied.set(false);
    }
  }
}
