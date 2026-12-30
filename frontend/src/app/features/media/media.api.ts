import { HttpClient, HttpEventType, HttpHeaders } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { filter, firstValueFrom, lastValueFrom, tap } from 'rxjs';

export type MediaKind = 'PHOTO' | 'INSPECTION' | 'RECORDING' | 'EVIDENCE' | 'STUDIO';

export const PICTURE_FILES = 'image/jpeg,image/png,image/webp,image/heic,image/heif,.heic,.heif';

export interface MediaDetails {
  caption: string | null;
  takenOn: string | null;
  microphone: string | null;
  distance: string | null;
  room: string | null;
  technique: string | null;
}

export interface MediaItem {
  id: string;
  kind: MediaKind;
  status: 'PROCESSING' | 'READY' | 'FAILED';
  fileName: string;
  sizeBytes: number;
  uploadedAt: string;
  failure: string | null;
  details: MediaDetails;
  cover: boolean;
  width: number | null;
  height: number | null;
  /** They stop working after a few minutes. */
  links: {
    thumbnail: string | null;
    standard: string | null;
    detail: string | null;
    /** Recordings and documents only. Pictures have the three sizes instead. */
    original: string | null;
    download: string;
  };
  /** Null for everything that can't be turned. */
  orientation: PhotoOrientation | null;
  version: number;
}

export interface PhotoOrientation {
  status: 'UNCHECKED' | 'AUTOMATIC' | 'UNCERTAIN' | 'CONFIRMED';
  /** By 180 degrees, compared with the original. */
  turned: boolean;
}

export interface Cover {
  cymbalId: string;
  thumbnail: string;
}

/** Browsers don't know every type, HEIC above all. The backend checks the content anyway. */
const TYPES_BY_EXTENSION: Record<string, string> = {
  jpg: 'image/jpeg',
  jpeg: 'image/jpeg',
  png: 'image/png',
  heic: 'image/heic',
  heif: 'image/heif',
  webp: 'image/webp',
  wav: 'audio/wav',
  flac: 'audio/flac',
  aif: 'audio/aiff',
  aiff: 'audio/aiff',
  mp3: 'audio/mpeg',
  m4a: 'audio/mp4',
  ogg: 'audio/ogg',
  opus: 'audio/ogg',
  webm: 'audio/webm',
  pdf: 'application/pdf',
};

export function contentTypeOf(file: File): string {
  const extension = file.name.split('.').at(-1)!.toLowerCase();
  return TYPES_BY_EXTENSION[extension] ?? file.type;
}

@Injectable({ providedIn: 'root' })
export class MediaApi {
  private readonly http = inject(HttpClient);
  private confirmed: Promise<void> = Promise.resolve();

  upload(
    cymbalId: string,
    kind: MediaKind,
    file: File,
    progress: (percent: number) => void,
  ): Promise<void> {
    return this.send(`/api/cymbals/${cymbalId}/media`, { kind }, file, progress);
  }

  /** Returns its id, because more is said about it right afterwards. */
  async uploadRecording(
    cymbalId: string,
    file: File,
    progress: (percent: number) => void,
  ): Promise<string> {
    const kind = 'RECORDING';
    const id = await this.store(`/api/cymbals/${cymbalId}/media`, { kind }, file, progress);
    await firstValueFrom(this.http.post(`/api/media/${id}/completion`, null));
    return id;
  }

  uploadEvidence(
    acquisitionId: string,
    file: File,
    progress: (percent: number) => void,
  ): Promise<void> {
    return this.send(`/api/acquisitions/${acquisitionId}/evidence`, {}, file, progress);
  }

  /** For a cymbal that is not registered yet. */
  uploadToDraft(
    draftId: string,
    kind: MediaKind,
    file: File,
    progress: (percent: number) => void,
  ): Promise<void> {
    return this.send(`/api/ingestions/${draftId}/files`, { kind }, file, progress);
  }

  /** A photo of one of several cymbals. Which one is decided later. */
  uploadToBatch(batchId: string, file: File, progress: (percent: number) => void): Promise<void> {
    return this.send(`/api/batches/${batchId}/files`, {}, file, progress);
  }

  /**
   * Sends the file straight to storage, then asks the backend to check it. Files can travel side by
   * side, but the vault lists them in the order they are confirmed, so that has to be the owner's.
   */
  private async send(
    path: string,
    purpose: { kind?: MediaKind },
    file: File,
    progress: (percent: number) => void,
  ): Promise<void> {
    const before = this.confirmed;
    let done!: () => void;
    this.confirmed = new Promise((resolve) => (done = resolve));
    try {
      const id = await this.store(path, purpose, file, progress);
      await before;
      await firstValueFrom(this.http.post(`/api/media/${id}/completion`, null));
    } finally {
      // Also after a failure, and never before the ones that came earlier.
      void before.then(done);
    }
  }

  private async store(
    path: string,
    purpose: { kind?: MediaKind },
    file: File,
    progress: (percent: number) => void,
  ): Promise<string> {
    const permission = await firstValueFrom(
      this.http.post<{ id: string; uploadUrl: string; headers: Record<string, string> }>(path, {
        ...purpose,
        fileName: file.name,
        contentType: contentTypeOf(file),
        sizeBytes: file.size,
      }),
    );
    await lastValueFrom(
      this.http
        .put(permission.uploadUrl, file, {
          headers: new HttpHeaders(permission.headers),
          observe: 'events',
          reportProgress: true,
          responseType: 'text',
        })
        .pipe(
          tap((event) => {
            if (event.type === HttpEventType.UploadProgress) {
              progress(Math.round((event.loaded / file.size) * 100));
            }
          }),
          filter((event) => event.type === HttpEventType.Response),
        ),
    );
    return permission.id;
  }

  status(id: string): Promise<{ status: MediaItem['status'] }> {
    return firstValueFrom(
      this.http.get<{ status: MediaItem['status'] }>(`/api/media/${id}/status`),
    );
  }

  describe(id: string, version: number, details: MediaDetails): Promise<unknown> {
    return firstValueFrom(this.http.put(`/api/media/${id}`, { version, ...details }));
  }

  /** What the owner says counts more than what was found automatically. */
  orient(id: string, version: number, turned: boolean): Promise<unknown> {
    return firstValueFrom(this.http.put(`/api/media/${id}/orientation`, { version, turned }));
  }

  chooseAsCover(id: string): Promise<unknown> {
    return firstValueFrom(this.http.post(`/api/media/${id}/cover`, null));
  }

  retry(id: string): Promise<unknown> {
    return firstValueFrom(this.http.post(`/api/media/${id}/retry`, null));
  }

  remove(id: string): Promise<unknown> {
    return firstValueFrom(this.http.delete(`/api/media/${id}`));
  }
}
