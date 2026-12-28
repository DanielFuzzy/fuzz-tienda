import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { AcquisitionInput, SOURCES } from '../acquisitions/acquisitions.api';
import {
  AssessmentInput,
  CYMBAL_TYPES,
  CymbalDetails,
  DEFECTS,
  GRADES,
} from '../collection/collection.api';
import { DeliveryInput } from '../deliveries/deliveries.api';
import type { LabelStatus } from '../qr/qr.api';
import { labels } from '../../shared/i18n/i18n';

export const FIELDS = labels({
  MANUFACTURER: 'Manufacturer',
  PRODUCT_LINE: 'Product line',
  MODEL_NAME: 'Model name',
  TYPE: 'Type',
  DIAMETER_INCHES: 'Diameter',
  ALLOY: 'Alloy',
  FINISH: 'Finish',
  MARKINGS: 'Logos and markings',
  SERIAL_NUMBER: 'Serial number',
  WEIGHT_GRAMS: 'Weight',
  PRODUCTION_YEAR: 'Production year',
  NOTES: 'Notes',
  CONDITION_GRADE: 'Overall condition',
  DEFECT: 'Possible damage',
  SOURCE: 'Where it came from',
  ACQUIRED_ON: 'Date of purchase',
  CURRENCY: 'Currency',
  PRICE: 'Price',
  SHIPPING: 'Shipping',
  FEES_AND_TAXES: 'Fees and taxes',
  SELLER: 'Seller',
  ORDER_NUMBER: 'Order number',
  ADVERTISED_CONDITION: 'Condition as advertised',
  EXPECTED_FROM: 'Expected from',
  EXPECTED_BY: 'Expected by',
  CARRIER: 'Carrier',
  TRACKING_NUMBER: 'Tracking number',
});
export type ProposedField = keyof typeof FIELDS;

/** Together they name one entry of the catalog, so they are used together. */
export const MODEL_FIELDS: readonly ProposedField[] = [
  'MANUFACTURER',
  'PRODUCT_LINE',
  'MODEL_NAME',
  'TYPE',
  'DIAMETER_INCHES',
  'ALLOY',
];

export const PURCHASE_FIELDS: readonly ProposedField[] = [
  'SOURCE',
  'ACQUIRED_ON',
  'CURRENCY',
  'PRICE',
  'SHIPPING',
  'FEES_AND_TAXES',
  'SELLER',
  'ORDER_NUMBER',
  'ADVERTISED_CONDITION',
];

export const DELIVERY_FIELDS: readonly ProposedField[] = [
  'EXPECTED_FROM',
  'EXPECTED_BY',
  'CARRIER',
  'TRACKING_NUMBER',
];

/** Never filled in without a click: an assessment is a lasting record of what the owner saw. */
export const CONDITION_FIELDS: readonly ProposedField[] = ['CONDITION_GRADE', 'DEFECT'];

/** What became of a suggestion, by its id. */
export type Decided = Record<string, 'used' | 'ignored'>;

export const CONFIDENCES = labels({
  HIGH: 'Clear',
  MEDIUM: 'Likely',
  LOW: 'Uncertain',
});

export interface Proposal {
  id: string;
  field: ProposedField;
  value: string;
  confidence: keyof typeof CONFIDENCES;
  /** The file it was read from, or null for the pasted text. */
  mediaId: string | null;
  evidence: string;
}

/** Who would look at the files, and whether that has been set up. */
export interface Analyst {
  available: boolean;
  name: string;
  /** It can write down what the owner says. */
  listens: boolean;
}

export interface PurchaseEmail {
  sender: string;
  subject: string | null;
  receivedAt: string;
  orderNumber: string | null;
  /** How many attachments could not be kept. */
  leftOut: number;
  /** Other emails about the same order. The cymbal is null while its draft is unfinished. */
  sameOrder: {
    draftId: string;
    subject: string | null;
    receivedAt: string;
    cymbalId: string | null;
  }[];
}

export const IGNORED = labels({
  SENDER_NOT_APPROVED: 'the sender is not on your list',
  SENDER_NOT_VERIFIED: 'nothing proves that it really came from this address',
  NOT_FETCHED: 'it could not be read. Forward it again',
  ACCESS_REFUSED: 'the mail service refused the API key. Check the setup',
});

/** Where emails about purchases can be forwarded to. */
export interface Mailbox {
  available: boolean;
  address: string | null;
  approvedSenders: string[];
  ignored: { sender: string | null; receivedAt: string; reason: keyof typeof IGNORED }[];
}

export interface Draft {
  id: string;
  status: 'OPEN' | 'ANALYZING' | 'ANALYZED' | 'CONFIRMED' | 'DISCARDED';
  text: string | null;
  /** What the owner said about earlier suggestions. */
  note: string | null;
  failure: string | null;
  cymbalId: string | null;
  analyst: Analyst;
  /** What was typed so far, in the format of the registration page. */
  form: string | null;
  /** The email that started this draft, if one did. */
  email: PurchaseEmail | null;
  proposals: Proposal[];
}

export interface DraftOverview {
  analyst: Analyst;
  /** The subject is null unless an email started the draft. */
  drafts: { id: string; createdAt: string; files: number; subject: string | null }[];
  mailbox: Mailbox;
}

export type CodeStatus = LabelStatus | 'NEW' | 'NOT_ISSUED';

/** A QR code that could be the label of the cymbal. */
export interface FoundCode {
  payload: string;
  status: CodeStatus;
  /** Null for a code that is not registered. */
  labelId: string | null;
  /** The cymbal it identifies already. */
  cymbalId: string | null;
  cymbalName: string | null;
  photos: string[];
  /** Other drafts with a photo of the same code. */
  alsoIn: string[];
  /** Nobody is sure that its photo shows this cymbal. */
  unsure: boolean;
}

export interface DraftCodes {
  searching: boolean;
  found: FoundCode[];
}

/** What the owner decided about the label. Without a payload the cymbal gets none. */
export interface LabelChoice {
  payload: string | null;
  scanned: boolean;
  checked: boolean;
}

/** The value the owner ended up with, or null when the suggestion was not used. */
export interface Decision {
  proposalId: string;
  finalValue: string | null;
}

export interface Confirmation {
  details: CymbalDetails;
  initialAssessment: AssessmentInput | null;
  /** Without a delivery the cymbal is already here. */
  acquisition: (AcquisitionInput & { delivery: DeliveryInput | null }) | null;
  decisions: Decision[];
  /** Has a listing written at once. It stays a draft. */
  prepareListing: boolean;
  /** Null when there was nothing to decide. */
  label: LabelChoice | null;
}

export interface Confirmed {
  cymbalId: string;
  listingId: string | null;
}

export function describeValue({ field, value }: Pick<Proposal, 'field' | 'value'>): string {
  switch (field) {
    case 'TYPE':
      return CYMBAL_TYPES[value as keyof typeof CYMBAL_TYPES];
    case 'CONDITION_GRADE':
      return GRADES[value as keyof typeof GRADES];
    case 'DEFECT':
      return DEFECTS[value as keyof typeof DEFECTS];
    case 'SOURCE':
      return SOURCES[value as keyof typeof SOURCES];
    case 'DIAMETER_INCHES':
      return `${value}″`;
    case 'WEIGHT_GRAMS':
      return `${value} g`;
    default:
      return value;
  }
}

@Injectable({ providedIn: 'root' })
export class IngestionApi {
  private readonly http = inject(HttpClient);

  async start(): Promise<string> {
    return (await firstValueFrom(this.http.post<{ id: string }>('/api/ingestions', null))).id;
  }

  analyze(id: string, text: string | null): Promise<unknown> {
    return firstValueFrom(this.http.post(`/api/ingestions/${id}/analysis`, { text }));
  }

  /** What a code is that the owner has scanned for this draft. Changes nothing. */
  look(id: string, payload: string): Promise<FoundCode> {
    return firstValueFrom(
      this.http.post<FoundCode>(`/api/ingestions/${id}/labels/look`, { payload }),
    );
  }

  keepForm(id: string, form: string): Promise<unknown> {
    return firstValueFrom(this.http.put(`/api/ingestions/${id}/form`, { form }));
  }

  confirm(id: string, confirmation: Confirmation): Promise<Confirmed> {
    return firstValueFrom(
      this.http.post<Confirmed>(`/api/ingestions/${id}/confirmation`, confirmation),
    );
  }

  /** Takes what an email says about a delivery over to the cymbal, and finishes the draft. */
  applyNews(id: string, cymbalId: string): Promise<unknown> {
    return firstValueFrom(this.http.post(`/api/ingestions/${id}/delivery-news`, { cymbalId }));
  }

  discard(id: string): Promise<unknown> {
    return firstValueFrom(this.http.delete(`/api/ingestions/${id}`));
  }
}
