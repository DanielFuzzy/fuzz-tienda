import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { Phrase, labels, text } from '../../shared/i18n/i18n';
import { Money } from '../../shared/money';
import { DefectType, Grade } from '../collection/collection.api';

export const LONGEST_TITLE = 99;
export const MOST_PHOTOS = 10;
export const MOST_EXPORTED = 10;

export const LISTING_STATUSES = labels({
  DRAFT: 'Draft',
  READY: 'Approved',
  EXPORTED: 'Exported, not confirmed',
  FAILED: 'Refused',
  PUBLISHED: 'Published',
  PAUSED: 'Paused',
  RESERVED: 'Reserved',
  SOLD: 'Sold',
  REMOVED: 'Withdrawn',
});
export type ListingStatus = keyof typeof LISTING_STATUSES;

/** What the owner reports, in the order the buttons appear. */
export const REPORTS: { status: ListingStatus; label: Phrase }[] = [
  { status: 'PUBLISHED', label: text('It is published') },
  { status: 'FAILED', label: text('It was refused') },
  { status: 'RESERVED', label: text('It is reserved') },
  { status: 'PAUSED', label: text('It is paused') },
  { status: 'SOLD', label: text('It is sold') },
  { status: 'REMOVED', label: text('Withdraw it') },
];

export const SALE_CONDITIONS = labels({
  NEW: 'New',
  LIKE_NEW: 'Used, like new',
  GOOD: 'Used, good',
  FAIR: 'Used, fair',
});
export type SaleCondition = keyof typeof SALE_CONDITIONS;

export const EXPORT_FIELDS = labels({
  TITLE: 'Title',
  PRICE: 'Price',
  CATEGORY: 'Category',
  CONDITION: 'Condition',
  PHOTO_FOLDER: 'Folder with the photos',
  DESCRIPTION: 'Description',
  LOCATION: 'Location',
  REFERENCE: 'Reference of the vault',
});
export type ExportField = keyof typeof EXPORT_FIELDS;
export const REQUIRED_FIELDS: ExportField[] = [
  'TITLE',
  'PRICE',
  'CATEGORY',
  'CONDITION',
  'PHOTO_FOLDER',
];

export interface ListingContent {
  title: string;
  description: string | null;
  price: Money | null;
  category: string | null;
  condition: SaleCondition | null;
  location: string | null;
  photos: string[];
}

export interface Listing {
  id: string;
  cymbal: { id: string; displayName: string; archived: boolean };
  status: ListingStatus;
  content: ListingContent;
  /** The price at the current rate, when the owner looks at another currency. */
  inReportingCurrency: { amount: Money; rateDate: string } | null;
  url: string | null;
  createdAt: string;
  updatedAt: string;
  exportedAt: string | null;
  publishedAt: string | null;
  next: ListingStatus[];
  editable: boolean;
  arrival: {
    /** Bought, but not here yet. */
    onItsWay: boolean;
    expectedFrom: string | null;
    expectedBy: string | null;
    /** False when the text says something else about it. */
    noteCurrent: boolean;
  };
  /** What the sale that ended it brought in. Null while that is not recorded. */
  soldFor: Money | null;
  version: number;
}

/** What the owner enters about a sale. Costs that are null are unknown, not zero. */
export interface SaleInput {
  soldOn: string;
  price: number;
  currency: string;
  fees: number | null;
  shipping: number | null;
  otherCosts: number | null;
  note: string | null;
}

export interface Sale {
  id: string;
  listingId: string | null;
  details: {
    soldOn: string;
    price: Money;
    costs: { fees: number | null; shipping: number | null; other: number | null };
    note: string | null;
  };
  /** The price of the listing that ended with it. */
  asked: Money | null;
  /** The price without the known costs. */
  received: number;
  costsKnown: boolean;
  version: number;
}

export interface SaleHistory {
  sales: Sale[];
  /** The latest first. */
  asked: { price: Money; approved: boolean; at: string }[];
  /** Recording a sale ends it. */
  openListing: boolean;
}

export interface ListingDetail {
  listing: Listing;
  usablePhotos: string[];
  condition: {
    grade: Grade;
    assessedOn: string;
    damage: { type: DefectType; description: string | null }[];
  } | null;
  estimate: { amount: Money; valuedOn: string } | null;
  /** Everything paid for it, in the reporting currency. */
  cost: Money | null;
  /** What the owner usually adds to the cost. */
  marginPercent: number | null;
  history: { status: ListingStatus; note: string | null; at: string }[];
}

export interface ExportTemplate {
  columns: { name: string; field: ExportField | null }[];
  separator: string;
}

export interface SellingSetup {
  location: string | null;
  category: string | null;
  marginPercent: number | null;
  photoFolder: string | null;
  template: ExportTemplate | null;
}

export function isExportable(listing: Listing): boolean {
  return ['READY', 'EXPORTED', 'FAILED'].includes(listing.status) && !listing.cymbal.archived;
}

export function isComplete(setup: SellingSetup): boolean {
  const filled = setup.template?.columns.map((column) => column.field) ?? [];
  return Boolean(setup.photoFolder) && REQUIRED_FIELDS.every((field) => filled.includes(field));
}

/** An estimate plus room to negotiate, or a cost plus a margin. Without cents. */
export function askingPrice(base: number, marginPercent: number): number {
  return Math.round(base * (1 + marginPercent / 100));
}

@Injectable({ providedIn: 'root' })
export class SalesApi {
  private readonly http = inject(HttpClient);

  async start(cymbalId: string): Promise<string> {
    const created = this.http.post<{ id: string }>(`/api/cymbals/${cymbalId}/listings`, null);
    return (await firstValueFrom(created)).id;
  }

  load(id: string): Promise<ListingDetail> {
    return firstValueFrom(this.http.get<ListingDetail>(`/api/listings/${id}`));
  }

  edit(id: string, version: number, content: ListingContent): Promise<unknown> {
    const { price, ...rest } = content;
    return firstValueFrom(
      this.http.put(`/api/listings/${id}`, {
        ...rest,
        version,
        price: price?.amount ?? null,
        currency: price?.currency ?? null,
      }),
    );
  }

  approve(id: string, version: number): Promise<unknown> {
    return firstValueFrom(this.http.post(`/api/listings/${id}/approval`, { version }));
  }

  /** Brings the line about the delivery up to date. */
  renewDeliveryNote(id: string, version: number): Promise<unknown> {
    return firstValueFrom(this.http.post(`/api/listings/${id}/delivery-note`, { version }));
  }

  report(
    listing: Listing,
    status: ListingStatus,
    url: string | null,
    note: string | null,
  ): Promise<unknown> {
    return firstValueFrom(
      this.http.post(`/api/listings/${listing.id}/status`, {
        version: listing.version,
        status,
        url,
        note,
      }),
    );
  }

  /** After the owner has changed it on the marketplace. */
  reprice(listing: Listing, price: Money): Promise<unknown> {
    return firstValueFrom(
      this.http.put(`/api/listings/${listing.id}/price`, {
        version: listing.version,
        price: price.amount,
        currency: price.currency,
      }),
    );
  }

  recordSale(cymbalId: string, sale: SaleInput): Promise<unknown> {
    return firstValueFrom(this.http.post(`/api/cymbals/${cymbalId}/sales`, sale));
  }

  correctSale({ id, version }: Sale, sale: SaleInput): Promise<unknown> {
    return firstValueFrom(this.http.put(`/api/sales/${id}`, { ...sale, version }));
  }

  removeSale({ id, version }: Sale): Promise<unknown> {
    return firstValueFrom(this.http.delete(`/api/sales/${id}`, { params: { version } }));
  }

  /** The file for ZapLister, with the name the server gave it. */
  async export(listings: string[]): Promise<{ name: string; file: Blob }> {
    try {
      const answer = await firstValueFrom(
        this.http.post(
          '/api/listings/export',
          { listings },
          { observe: 'response', responseType: 'blob' },
        ),
      );
      const name = /filename="([^"]+)"/.exec(answer.headers.get('content-disposition') ?? '');
      return { name: name?.[1] ?? 'cymbal-vault.zip', file: answer.body! };
    } catch (error) {
      // What went wrong arrives as a file too.
      if (error instanceof HttpErrorResponse && error.error instanceof Blob) {
        const problem = await error.error.text();
        throw new HttpErrorResponse({
          status: error.status,
          error: problem.startsWith('{') ? JSON.parse(problem) : null,
        });
      }
      throw error;
    }
  }

  saveSetup(setup: SellingSetup): Promise<unknown> {
    return firstValueFrom(this.http.put('/api/sales/setup', setup));
  }

  readTemplate(file: File): Promise<ExportTemplate> {
    return firstValueFrom(
      this.http.post<ExportTemplate>('/api/sales/setup/template', file, {
        headers: { 'content-type': 'application/octet-stream' },
      }),
    );
  }
}
