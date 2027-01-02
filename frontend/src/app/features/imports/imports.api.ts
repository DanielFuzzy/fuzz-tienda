import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, firstValueFrom } from 'rxjs';
import { labels } from '../../shared/i18n/i18n';
import { Todo } from '../todo/todo';
import { Quote } from '../scout/scout.api';

/** The amounts one by one, in the order in which they are paid. */
export const EBAY_AMOUNTS = ['price', 'shipping', 'salesTax'] as const;
export const ESTAFETA_AMOUNTS = ['fee', 'importTax', 'iva', 'other'] as const;
export const AMOUNT_NAMES = labels({
  price: 'Price of the cymbal',
  shipping: 'Shipping to Laredo',
  salesTax: 'Sales tax in Texas',
  fee: "Estafeta's fee",
  importTax: 'Import tax',
  iva: 'IVA',
  other: 'Storage, insurance or other',
});

export type ImportStep =
  | 'BOUGHT'
  | 'SHIPPED'
  | 'IN_LAREDO'
  | 'CHARGED'
  | 'PAID'
  | 'IN_MEXICO'
  | 'DELIVERED'
  | 'REGISTERED';

export const STEPS: ImportStep[] = [
  'BOUGHT',
  'SHIPPED',
  'IN_LAREDO',
  'CHARGED',
  'PAID',
  'IN_MEXICO',
  'DELIVERED',
  'REGISTERED',
];

export const STEP_NAMES = labels({
  BOUGHT: 'Bought on eBay',
  SHIPPED: 'Sent by the seller',
  IN_LAREDO: 'At Estafeta in Laredo',
  CHARGED: 'Estafeta says what to pay',
  PAID: 'Estafeta paid',
  IN_MEXICO: 'On its way in Mexico',
  DELIVERED: 'In your hands',
  REGISTERED: 'Registered with its real cost',
});

export type WaitingFor = 'SELLER' | 'CARRIER' | 'ESTAFETA' | 'OWNER' | 'NOBODY';

export const WAITING_FOR = labels({
  SELLER: 'Waiting for the seller',
  CARRIER: 'Waiting for the parcel to reach Laredo',
  ESTAFETA: 'Waiting for Estafeta',
  OWNER: 'Your turn',
  NOBODY: 'Finished',
});

/** In US dollars. Null means "not known", never zero. */
export interface ImportCosts {
  price: number | null;
  shipping: number | null;
  salesTax: number | null;
  fee: number | null;
  importTax: number | null;
  iva: number | null;
  other: number | null;
}

export interface CostsView extends ImportCosts {
  toEbay: number | null;
  toEstafeta: number | null;
  total: number | null;
  complete: boolean;
}

export const NO_COSTS: ImportCosts = {
  price: null,
  shipping: null,
  salesTax: null,
  fee: null,
  importTax: null,
  iva: null,
  other: null,
};

export type Charges = Pick<ImportCosts, 'fee' | 'importTax' | 'iva' | 'other'>;

export interface Numbers {
  carrier: string | null;
  tracking: string | null;
  operation: string | null;
  estafeta: string | null;
}

export interface ImportView {
  id: string;
  offerId: string | null;
  name: string;
  orderNumber: string | null;
  note: string | null;
  step: ImportStep;
  next: ImportStep | null;
  waitingFor: WaitingFor;
  open: boolean;
  steps: { step: ImportStep; on: string }[];
  expected: CostsView;
  paid: CostsView;
  numbers: Numbers;
  receipt: { askedOn: string | null; sentOn: string | null };
  freeUntil: string | null;
  answerBy: string | null;
  cymbal: { id: string; displayName: string } | null;
  cancellation: { on: string; reason: string | null } | null;
  version: number;
}

export interface NewImport {
  offerId: string | null;
  name: string;
  orderNumber: string | null;
  note: string | null;
  boughtOn: string;
  expected: ImportCosts | null;
  paid: ImportCosts;
}

/** What a quote expected. Null without a total, because parts of it alone would mislead. */
export function expectedOf(quote: Quote | null | undefined): ImportCosts | null {
  if (!quote?.total) {
    return null;
  }
  return {
    price: quote.price?.amount ?? null,
    shipping: quote.shipping?.amount ?? null,
    salesTax: quote.salesTax?.amount ?? null,
    fee: quote.fee?.amount ?? null,
    importTax: quote.importTax?.amount ?? null,
    iva: quote.iva?.amount ?? null,
    other: null,
  };
}

/** What is typed into a field for an amount. Empty is not known. */
export function amount(text: string): number | null {
  return text.trim() === '' ? null : Number(text);
}

/** Estafeta's own page. Nothing is ever paid through a link from an email. */
export const ESTAFETA_ACCOUNT = 'https://www.estafetamembers.com/Ebay_Site_UI/LoginEbay.aspx';
export const ESTAFETA_TRACKING = 'https://www.estafeta.com';
/** From Estafeta's list of what can be imported, for whatever is not on it. */
export const ESTAFETA_QUESTIONS = 'informes.ebay@estafeta.com';

/** In English, because most sellers are in the United States. */
export const SELLER_MESSAGE =
  'Hello! Please write the full shipping address on the label exactly as it is in the order, ' +
  'including the code that starts with C1-. Could you also put a printed copy of the eBay ' +
  'receipt in the box, and pack the cymbal flat and well padded? Thank you!';

/** In Spanish, because Estafeta answers in it. */
export const ESTAFETA_QUESTION = {
  subject: '¿Se pueden importar platillos de batería?',
  body:
    'Hola:\n\nQuiero comprar en eBay platillos de batería de metal, nuevos y usados, y traerlos ' +
    'con Estafeta Members. Los instrumentos musicales no aparecen en su lista.\n\n' +
    '1. ¿Se pueden importar? ¿Necesitan algún permiso?\n' +
    '2. ¿El impuesto de importación depende del país donde se fabricó o del país desde donde se envía?\n' +
    '3. ¿El límite de 50 USD cuenta solo el precio del artículo, o también el envío a Laredo?\n' +
    '4. Algunos platillos son para revender. ¿Puedo usar Estafeta Members, o qué servicio me ' +
    'corresponde y cuánto cuesta?\n\nGracias.',
};

@Injectable({ providedIn: 'root' })
export class ImportsApi {
  private readonly http = inject(HttpClient);
  private readonly todo = inject(Todo);

  start(purchase: NewImport): Promise<{ id: string }> {
    return this.send(this.http.post<{ id: string }>('/api/imports', purchase));
  }

  advance(
    one: ImportView,
    step: ImportStep,
    on: string,
    numbers: Partial<Numbers>,
    charges: Charges | null,
  ): Promise<unknown> {
    return this.change(
      this.http.post(`/api/imports/${one.id}/steps`, {
        version: one.version,
        step,
        on,
        numbers,
        charges,
      }),
    );
  }

  undo(one: ImportView): Promise<unknown> {
    return this.change(
      this.http.delete(`/api/imports/${one.id}/steps/last`, { params: { version: one.version } }),
    );
  }

  receipt(one: ImportView, what: 'request' | 'sent', on: string): Promise<unknown> {
    return this.put(one, `receipt/${what}`, { on });
  }

  register(one: ImportView, cymbalId: string, on: string, onlyLink: boolean): Promise<unknown> {
    return this.put(one, 'cymbal', { cymbalId, on, onlyLink });
  }

  cancel(one: ImportView, on: string, reason: string | null): Promise<unknown> {
    return this.put(one, 'cancellation', { on, reason });
  }

  reopen(one: ImportView): Promise<unknown> {
    return this.change(
      this.http.delete(`/api/imports/${one.id}/cancellation`, {
        params: { version: one.version },
      }),
    );
  }

  edit(
    one: ImportView,
    changed: {
      name: string;
      orderNumber: string | null;
      note: string | null;
      paid: ImportCosts;
      numbers: Numbers;
    },
  ): Promise<unknown> {
    return this.change(
      this.http.put(`/api/imports/${one.id}`, { version: one.version, ...changed }),
    );
  }

  private put(one: ImportView, path: string, body: object): Promise<unknown> {
    return this.change(
      this.http.put(`/api/imports/${one.id}/${path}`, { version: one.version, ...body }),
    );
  }

  private change(request: Observable<unknown>): Promise<unknown> {
    return this.send(request);
  }

  private async send<T>(request: Observable<T>): Promise<T> {
    const answer = await firstValueFrom(request);
    this.todo.reload();
    return answer;
  }
}

/** Whether the cymbal has a purchase already, so that it can only be linked. */
export const alreadyBought = (error: unknown) =>
  error instanceof HttpErrorResponse && error.error?.code === 'import_purchase_exists';
