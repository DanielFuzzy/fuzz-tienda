import { httpResource } from '@angular/common/http';
import { Component, computed, input } from '@angular/core';
import { TranslatePipe, t } from '../../shared/i18n/i18n';
import { ShopContact } from './showroom.api';

/** Where to ask for a factura. The shop makes it by hand, so this only opens a message. */
@Component({
  selector: 'cv-factura-note',
  imports: [TranslatePipe],
  template: `
    @if (links(); as to) {
      <p>{{ 'Do you need a factura? Write to us with your order number.' | t }}</p>
      <div class="actions">
        @if (to.whatsapp) {
          <a class="button" [href]="to.whatsapp" target="_blank" rel="noopener">WhatsApp</a>
        }
        @if (to.messenger) {
          <a class="button" [href]="to.messenger" target="_blank" rel="noopener">Messenger</a>
        }
      </div>
    }
  `,
  styles: `
    p {
      margin: 0 0 0.6rem;
    }
  `,
})
export class FacturaNote {
  /** The number of the order. */
  readonly order = input.required<string>();

  private readonly contact = httpResource<ShopContact>(() => '/api/showroom/contact');
  /** Null when the owner has set neither. */
  protected readonly links = computed(() => {
    const to = this.contact.hasValue() ? this.contact.value() : null;
    if (!to?.whatsapp && !to?.messenger) {
      return null;
    }
    const text = encodeURIComponent(t('Hi, I need a factura for my order {0}.', this.order()));
    return {
      whatsapp: to.whatsapp && `https://wa.me/${to.whatsapp}?text=${text}`,
      messenger: to.messenger && `https://m.me/${to.messenger}?text=${text}`,
    };
  });
}
