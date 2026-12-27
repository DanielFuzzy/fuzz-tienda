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
export type Profile = 'SINGLE_CYMBAL' | 'HI_HAT_PAIR_OVERLAPPED' | 'DETAIL';
export type Light = 'LEFT' | 'ABOVE' | 'RIGHT';
export type Concern =
  | 'RIM_PARTLY_HIDDEN'
  | 'HOLE_NOT_FOUND'
  | 'MUCH_LEFT_OUT'
  | 'SOFT_EDGE'
  | 'SMALL_PHOTO'
  | 'DARK_PHOTO'
  | 'PAIR_SIZES_DIFFER'
  | 'SIMILAR_PHOTO';

export const PROFILE_NAMES = labels<Profile>({
  SINGLE_CYMBAL: 'One cymbal',
  HI_HAT_PAIR_OVERLAPPED: 'Both hi-hats together',
  DETAIL: 'Close-ups, blurred',
});

export const LIGHT_NAMES = labels<Light>({
  LEFT: 'From the left',
  ABOVE: 'From above',
  RIGHT: 'From the right',
});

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
  MUCH_LEFT_OUT:
    'A large part beside the cymbal was cut away. If that was the second hi-hat, discard this and choose the photo again as a pair.',
  SOFT_EDGE: 'The edge is blurred. Look at it closely.',
  SMALL_PHOTO: 'This photo is small. The original from the camera would be better.',
  DARK_PHOTO:
    'This photo is dark. The app never brightens the metal, so take it again with more light.',
  PAIR_SIZES_DIFFER:
    'The two cymbals differ in size in this photo. The size follows the one in front.',
  SIMILAR_PHOTO: 'Another photo looks almost the same.',
});

/** Shares of the picture or of the background, and degrees for the rotation. */
export interface Layout {
  x: number;
  y: number;
  size: number;
  rotation: number;
  cropLeft: number;
  cropTop: number;
  cropSide: number;
  light: Light;
}

/** One finished picture and what it was made with. The links stop working after a few minutes. */
export interface MadePicture {
  id: string;
  picture: string;
  backgroundId: string;
  background: string;
  backgroundPicture: string;
  layout: Layout;
  seed: number;
  /** False when the size could not be calculated from the diameter. */
  trueToSize: boolean;
  createdAt: string;
}

export interface StudioPhoto {
  id: string;
  sourceId: string;
  fileName: string;
  status: 'ANALYZING' | 'NEEDS_REVIEW' | 'ACCEPTED' | 'COMPOSING' | 'COMPOSED' | 'READY' | 'FAILED';
  /** The app started it and nobody has looked at it yet. */
  automatic: boolean;
  profile: Profile;
  /** Before the review a suggestion, or null. */
  view: StudioView | null;
  choices: StudioView[];
  concerns: Concern[];
  failure: string | null;
  /** Stops working after a few minutes. */
  preview: string | null;
  /** Those that this photo can be put in front of. Empty before the review. */
  backgrounds: { id: string; name: string }[];
  /** Why there are none, or null. */
  noBackground: string | null;
  result: MadePicture | null;
  /** Made of this photo before, newest first. */
  earlier: MadePicture[];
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

/** Centre and diameter of a cymbal, as shares of the picture. */
export interface Placement {
  x: number;
  y: number;
  size: number;
}

/** How far pictures may differ: shares, and degrees for the rotation. */
export interface Variation {
  across: number;
  down: number;
  scale: number;
  framing: number;
  rotation: number;
}

export interface BackgroundSettings {
  name: string;
  profiles: Profile[];
  views: StudioView[];
  placement: Placement;
  /** What the size stands for. Null as long as the background has no scale. */
  referenceInches: number | null;
  light: Light;
  variation: Variation;
  enabled: boolean;
}

export interface Background {
  id: string;
  /** Stops working after a few minutes. */
  picture: string;
  createdAt: string;
  settings: BackgroundSettings;
}

/** Without anything, a background is chosen by chance. */
export interface ComposeRequest {
  backgroundId?: string;
  /** An earlier picture to make again exactly as it was. */
  compositionId?: string;
}

const FILE = { headers: { 'content-type': 'application/octet-stream' } };

@Injectable({ providedIn: 'root' })
export class StudioApi {
  private readonly http = inject(HttpClient);

  load(cymbalId: string): Promise<Studio> {
    return firstValueFrom(this.http.get<Studio>(`/api/cymbals/${cymbalId}/studio`));
  }

  start(cymbalId: string, mediaIds: string[], pair: boolean): Promise<unknown> {
    return firstValueFrom(this.http.post(`/api/cymbals/${cymbalId}/studio`, { mediaIds, pair }));
  }

  accept(photo: StudioPhoto, view: StudioView): Promise<unknown> {
    return firstValueFrom(
      this.http.post(`/api/studio/photos/${photo.id}/acceptance`, { view, version: photo.version }),
    );
  }

  compose(id: string, request: ComposeRequest): Promise<unknown> {
    return firstValueFrom(this.http.post(`/api/studio/photos/${id}/composition`, request));
  }

  approve(photo: StudioPhoto): Promise<unknown> {
    return firstValueFrom(
      this.http.post(`/api/studio/photos/${photo.id}/approval`, { version: photo.version }),
    );
  }

  replaceLogo(file: File): Promise<unknown> {
    return firstValueFrom(this.http.put('/api/studio/logo', file, FILE));
  }

  addBackground(name: string, file: File): Promise<{ id: string }> {
    return firstValueFrom(
      this.http.post<{ id: string }>('/api/studio/backgrounds', file, {
        ...FILE,
        params: { name },
      }),
    );
  }

  changeBackground(id: string, settings: BackgroundSettings): Promise<unknown> {
    return firstValueFrom(this.http.put(`/api/studio/backgrounds/${id}`, settings));
  }

  reject(id: string): Promise<unknown> {
    return firstValueFrom(this.http.post(`/api/studio/photos/${id}/rejection`, null));
  }

  retry(id: string): Promise<unknown> {
    return firstValueFrom(this.http.post(`/api/studio/photos/${id}/retry`, null));
  }
}
