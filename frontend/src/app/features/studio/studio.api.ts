import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { labels } from '../../shared/i18n/i18n';

export type StudioView =
  | 'FRONT'
  | 'ISOMETRIC'
  | 'BACK'
  | 'DETAIL_EDGE'
  | 'DETAIL_SURFACE'
  | 'DETAIL_LOGO'
  | 'DETAIL_DEFECT';
export type Concern =
  'RIM_PARTLY_HIDDEN' | 'HOLE_NOT_FOUND' | 'SOFT_EDGE' | 'SMALL_PHOTO' | 'SIMILAR_PHOTO';

export const VIEW_NAMES = labels<StudioView>({
  FRONT: 'Front, whole',
  ISOMETRIC: 'At an angle, whole',
  BACK: 'Back, whole',
  DETAIL_EDGE: 'Close-up of the edge',
  DETAIL_SURFACE: 'Close-up of the surface',
  DETAIL_LOGO: 'Close-up of a logo or stamp',
  DETAIL_DEFECT: 'Close-up of damage',
});

export const CONCERN_TEXTS = labels<Concern>({
  RIM_PARTLY_HIDDEN: 'Part of the rim is hidden. Check that nothing is missing.',
  HOLE_NOT_FOUND: 'The hole in the middle was not found, so it still shows the old background.',
  SOFT_EDGE: 'The edge is blurred. Look at it closely.',
  SMALL_PHOTO: 'This photo is small. The original from the camera would be better.',
  SIMILAR_PHOTO: 'Another photo looks almost the same.',
});

export interface StudioPhoto {
  id: string;
  sourceId: string;
  fileName: string;
  status: 'ANALYZING' | 'NEEDS_REVIEW' | 'ACCEPTED' | 'COMPOSING' | 'COMPOSED' | 'READY' | 'FAILED';
  /** Before the review a suggestion, or null. */
  view: StudioView | null;
  choices: StudioView[];
  concerns: Concern[];
  failure: string | null;
  /** Stops working after a few minutes. */
  preview: string | null;
  /** The finished picture. Stops working after a few minutes too. */
  result: string | null;
  version: number;
}

export interface Studio {
  /** False until the cut-out service has been set up. */
  available: boolean;
  photos: StudioPhoto[];
}

/** The sides of one cymbal, cut out of its own photos. Null for a side without such a photo. */
export interface CymbalFace {
  cymbalId: string;
  front: string | null;
  back: string | null;
}

export type LookPart = 'STRAIGHT' | 'ANGLED' | 'LOGO';

/** Centre and longest side of a whole cymbal, as shares of the picture. */
export interface Placement {
  x: number;
  y: number;
  size: number;
}

export interface LookPartView {
  part: LookPart;
  picture: string;
  /** Null for the logo. */
  placement: Placement | null;
}

@Injectable({ providedIn: 'root' })
export class StudioApi {
  private readonly http = inject(HttpClient);

  load(cymbalId: string): Promise<Studio> {
    return firstValueFrom(this.http.get<Studio>(`/api/cymbals/${cymbalId}/studio`));
  }

  start(cymbalId: string, mediaIds: string[]): Promise<unknown> {
    return firstValueFrom(this.http.post(`/api/cymbals/${cymbalId}/studio`, { mediaIds }));
  }

  accept(photo: StudioPhoto, view: StudioView): Promise<unknown> {
    return firstValueFrom(
      this.http.post(`/api/studio/photos/${photo.id}/acceptance`, { view, version: photo.version }),
    );
  }

  compose(id: string): Promise<unknown> {
    return firstValueFrom(this.http.post(`/api/studio/photos/${id}/composition`, null));
  }

  approve(photo: StudioPhoto): Promise<unknown> {
    return firstValueFrom(
      this.http.post(`/api/studio/photos/${photo.id}/approval`, { version: photo.version }),
    );
  }

  replaceLook(part: LookPart, file: File): Promise<unknown> {
    return firstValueFrom(
      this.http.put(`/api/studio/look/${part}`, file, {
        headers: { 'content-type': 'application/octet-stream' },
      }),
    );
  }

  place(part: LookPart, placement: Placement): Promise<unknown> {
    return firstValueFrom(this.http.put(`/api/studio/look/${part}/placement`, placement));
  }

  reject(id: string): Promise<unknown> {
    return firstValueFrom(this.http.post(`/api/studio/photos/${id}/rejection`, null));
  }

  retry(id: string): Promise<unknown> {
    return firstValueFrom(this.http.post(`/api/studio/photos/${id}/retry`, null));
  }
}
