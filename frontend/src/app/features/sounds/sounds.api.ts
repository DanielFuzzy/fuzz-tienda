import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { labels } from '../../shared/i18n/i18n';
import { CymbalType } from '../collection/collection.api';

export const READINESS = labels({
  NO_RECORDINGS: 'No recordings',
  INCOMPLETE: 'Incomplete',
  NEEDS_REVIEW: 'Needs review',
  READY: 'Ready',
});
export type Readiness = keyof typeof READINESS;

export const RECORDING_STATUS = labels({
  QUEUED: 'Waiting to be prepared…',
  PROCESSING: 'Being prepared…',
  NEEDS_REVIEW: 'Waits for your approval',
  APPROVED: 'Approved',
  REJECTED: 'Rejected',
  FAILED: 'Failed',
  SUPERSEDED: 'Replaced by another one',
});
export type RecordingStatus = keyof typeof RECORDING_STATUS;

export const FLAGS = labels({
  CLIPPED: 'The loudest moments seem to be cut off. Record it again with less gain if you can.',
  QUIET: 'Still quiet. It was raised only as far as allowed.',
  NOISY: 'There seems to be a lot of background noise.',
  DECAY_CUT_OFF: 'The cymbal still seems to ring when the recording ends.',
  END_UNSURE: 'The end was not clear, so nothing was cut there. Set it yourself if you like.',
  DAMAGED: 'Some parts of the file could not be read. Listen to all of it.',
});
export type Flag = keyof typeof FLAGS;

export type CaptureMethod = 'BROWSER_MICROPHONE' | 'UPLOAD';

/** What the owner says. Null means unknown, and nothing is guessed. */
export interface Said {
  microphone: string | null;
  audioInterface: string | null;
  notes: string | null;
}

/** One prepared version. Its link stops working after a few minutes. */
export interface Take {
  id: string;
  number: number;
  createdAt: string;
  live: boolean;
  /** Seconds of the original. */
  from: number;
  to: number;
  gainDb: number;
  peakBefore: number;
  peakAfter: number;
  noiseDb: number | null;
  flags: Flag[];
  seconds: number;
  /** From 0 to 100. */
  peaks: number[];
  sourcePeaks: number[];
  link: string;
}

export interface Recording extends Said {
  id: string;
  categoryId: string;
  fileName: string;
  status: RecordingStatus;
  failure: string | null;
  /** Whether visitors hear one of its versions now. */
  live: boolean;
  captureMethod: CaptureMethod;
  deviceLabel: string | null;
  codec: string | null;
  sampleRate: number | null;
  bitDepth: number | null;
  channels: number | null;
  seconds: number | null;
  createdAt: string;
  createdBy: string;
  decidedAt: string | null;
  decidedBy: string | null;
  original: string;
  /** Finished ones only, the latest first. */
  takes: Take[];
  version: number;
}

export interface Slot {
  categoryId: string;
  key: string;
  label: string;
  required: boolean;
  /** Where the stick strikes this cymbal. Null when nothing strikes it. */
  x: number | null;
  y: number | null;
  /** Whether the owner has set this point for this cymbal. */
  placed: boolean;
  recordings: Recording[];
}

export interface SoundProfile {
  cymbalId: string;
  type: CymbalType;
  readiness: Readiness;
  slots: Slot[];
  /** Of categories that no longer belong to this type. */
  others: Recording[];
  /** Uploaded, but nobody has said yet what they are. */
  unassigned: { mediaId: string; fileName: string; uploadedAt: string; link: string }[];
  mostSeconds: number;
  mostMegabytes: number;
}

export interface LibraryRow {
  cymbalId: string;
  name: string;
  type: CymbalType;
  diameterInches: number | null;
  readiness: Readiness;
  required: number;
  approved: number;
  waiting: number;
}

export interface Category {
  id: string;
  key: string;
  label: string;
  builtIn: boolean;
}

export interface CategoryUse {
  categoryId: string;
  required: boolean;
  active: boolean;
  x: number | null;
  y: number | null;
}

export interface Categories {
  categories: Category[];
  uses: { type: CymbalType; uses: CategoryUse[] }[];
}

@Injectable({ providedIn: 'root' })
export class SoundsApi {
  private readonly http = inject(HttpClient);

  profile(cymbalId: string): Promise<SoundProfile> {
    return firstValueFrom(this.http.get<SoundProfile>(`/api/cymbals/${cymbalId}/sounds`));
  }

  add(
    cymbalId: string,
    what: {
      mediaId: string;
      categoryId: string;
      captureMethod: CaptureMethod;
      deviceLabel: string | null;
    } & Partial<Said>,
  ): Promise<unknown> {
    return firstValueFrom(this.http.post(`/api/cymbals/${cymbalId}/sounds`, what));
  }

  describe(recording: Recording, categoryId: string, said: Said): Promise<unknown> {
    const { version } = recording;
    return firstValueFrom(
      this.http.put(`/api/sounds/${recording.id}/details`, { categoryId, ...said, version }),
    );
  }

  /** Null lets the app find the start or the end. */
  again(recording: Recording, from: number | null, to: number | null): Promise<unknown> {
    const { version } = recording;
    return firstValueFrom(
      this.http.post(`/api/sounds/${recording.id}/takes`, { from, to, version }),
    );
  }

  approve(recording: Recording, takeId: string): Promise<unknown> {
    const { version } = recording;
    return firstValueFrom(
      this.http.post(`/api/sounds/${recording.id}/approval`, { takeId, version }),
    );
  }

  reject(recording: Recording): Promise<unknown> {
    const { version } = recording;
    return firstValueFrom(this.http.post(`/api/sounds/${recording.id}/rejection`, { version }));
  }

  /** Those that are left out go back to the usual points. */
  strike(cymbalId: string, points: { categoryId: string; x: number; y: number }[]) {
    return firstValueFrom(this.http.put(`/api/cymbals/${cymbalId}/strike-points`, { points }));
  }

  addCategory(label: string): Promise<{ id: string }> {
    return firstValueFrom(this.http.post<{ id: string }>('/api/sound-categories', { label }));
  }

  assign(type: CymbalType, uses: CategoryUse[]): Promise<unknown> {
    return firstValueFrom(this.http.put(`/api/sound-categories/types/${type}`, { uses }));
  }
}
