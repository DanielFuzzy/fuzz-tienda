import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { labels } from '../../shared/i18n/i18n';
import { Box, Lie } from '../showroom/lie';
import { CymbalFace, StudioView } from './studio.api';

export const SHOOT_STYLES = labels({
  DARK_PREMIUM: 'Dark premium studio',
  VINTAGE_STUDIO: 'Vintage recording studio',
  CLEAN_STUDIO: 'Clean professional studio',
});
export type ShootStyle = keyof typeof SHOOT_STYLES;

export const SHOT_ROLES = labels({
  HERO: 'Main picture',
  ALTERNATE: 'Another angle',
  REVERSE: 'role|Back',
  SIDE_PROFILE: 'From the side',
  DETAIL: 'Close-up',
  PLAYING: 'Sound scene',
});
export type ShotRole = keyof typeof SHOT_ROLES;

export const STANDS = labels({
  STRAIGHT: 'Straight stand',
  BOOM: 'Boom stand',
  HI_HAT: 'Hi-hat stand',
  NONE: 'No stand',
});
export type Stand = keyof typeof STANDS;

export const SHOOT_STATUS = labels({
  DRAFT: 'Draft',
  QUEUED: 'Preparing the room…',
  GENERATING: 'Making the pictures…',
  REVIEW: 'Waits for your approval',
  PARTIALLY_APPROVED: 'Approved pictures that visitors don’t see yet',
  APPROVED: 'Published',
  FAILED: 'Failed',
  CANCELLED: 'Cancelled',
});
export type ShootStatus = keyof typeof SHOOT_STATUS;

export type ShotStatus =
  | 'PLANNED'
  | 'GENERATING'
  | 'REVIEW'
  | 'APPROVED'
  | 'SUPERSEDED'
  | 'REJECTED'
  | 'FAILED'
  | 'NOT_AVAILABLE';

/** How a photo was taken. The elevation is 90 straight above the cymbal, and 0 level with it. */
export interface ShootAngle {
  elevation: number;
  fit: 'PLAYING' | 'CLOSE' | 'POOR';
  holeFound: boolean;
  light: 'LEFT' | 'ABOVE' | 'RIGHT';
  warmth: 'COOL' | 'NEUTRAL' | 'WARM';
}

export interface Scenery {
  sight: { pose: { roundness: number; towards: number } };
  holeX: number;
  holeY: number;
  rimX: number;
  rimY: number;
  rimDiameter: number;
  standVersion: number | null;
}

/** A picture of the cymbal without its room, and how it lies in there. */
export interface CymbalAlone {
  address: string;
  lie: Lie | null;
}

/** Links stop working after a few minutes. */
export interface ShootPicture {
  id: string;
  role: ShotRole;
  /** The version among those for the same purpose. */
  number: number;
  photoId: string | null;
  status: ShotStatus;
  failure: string | null;
  stand: Stand | null;
  published: boolean;
  large: string | null;
  small: string | null;
  /** The cymbal alone. Null for close-ups. */
  cymbal: string | null;
  box: Box | null;
  /** How the cymbal lies in it. Null for close-ups and those from before it was measured. */
  scenery: Scenery | null;
  angle: ShootAngle | null;
  /** Whether the light of the photo could have come from this room. */
  lightMatches: boolean;
}

export interface Shoot {
  id: string;
  style: ShootStyle;
  sceneId: string | null;
  stand: Stand;
  status: ShootStatus;
  failure: string | null;
  /** Whether visitors see any of its pictures now. */
  live: boolean;
  createdAt: string;
  pictures: ShootPicture[];
  version: number;
}

export interface ShootPhoto {
  id: string;
  view: StudioView;
  preview: string;
  roles: ShotRole[];
  /** Null while it was not measured, and for pairs. */
  angle: ShootAngle | null;
}

export interface CymbalShoots {
  painter: { available: boolean; provider: string };
  /** The one whose light and view suit the photo that would be played. */
  suggested: ShootStyle;
  photos: ShootPhoto[];
  /** The latest first. */
  shoots: Shoot[];
}

export interface Scene {
  id: string;
  style: ShootStyle;
  origin: string;
  createdAt: string;
  /** Null for one that comes with the app. */
  picture: string | null;
}

export const sceneOf = (scene: Scene) => scene.picture ?? `/api/studio/scenes/${scene.id}/picture`;

function lieOf({ box, scenery }: ShootPicture): Lie | null {
  if (!box || !scenery) {
    return null;
  }
  const { sight, rimX, rimY, rimDiameter, holeX, holeY, standVersion } = scenery;
  const { roundness, towards } = sight.pose;
  const held = standVersion !== null;
  return {
    ...box,
    rim: { x: rimX, y: rimY, diameter: rimDiameter, roundness, towards, holeX, holeY, held },
  };
}

@Injectable({ providedIn: 'root' })
export class ShootsApi {
  private readonly http = inject(HttpClient);

  load(cymbalId: string): Promise<CymbalShoots> {
    return firstValueFrom(this.http.get<CymbalShoots>(`/api/cymbals/${cymbalId}/shoots`));
  }

  /** As visitors see it, or else its accepted front. Null while there is neither. */
  async cymbalAlone(cymbalId: string): Promise<CymbalAlone | null> {
    const { shoots } = await this.load(cymbalId);
    const published = shoots
      .flatMap((shoot) => shoot.pictures)
      .filter((each) => each.published && each.cymbal);
    const main =
      published.find((each) => each.role === 'PLAYING') ??
      published.find((each) => each.role === 'HERO') ??
      published.at(0);
    if (main) {
      return { address: main.cymbal!, lie: lieOf(main) };
    }
    const [face] = await firstValueFrom(
      this.http.get<CymbalFace[]>('/api/studio/faces', { params: { cymbalIds: cymbalId } }),
    );
    return face?.front ? { address: face.front, lie: null } : null;
  }

  scenes(): Promise<Scene[]> {
    return firstValueFrom(this.http.get<Scene[]>('/api/studio/scenes'));
  }

  addScene(style: ShootStyle, file: File): Promise<{ id: string }> {
    return firstValueFrom(
      this.http.post<{ id: string }>('/api/studio/scenes', file, {
        headers: { 'content-type': 'application/octet-stream' },
        params: { style },
      }),
    );
  }

  plan(cymbalId: string, style: ShootStyle): Promise<unknown> {
    return firstValueFrom(this.http.post(`/api/cymbals/${cymbalId}/shoots`, { style }));
  }

  replan(shoot: Shoot, photos: Partial<Record<ShotRole, string>>, stand: Stand): Promise<unknown> {
    const { version } = shoot;
    return firstValueFrom(
      this.http.put(`/api/studio/shoots/${shoot.id}/plan`, { photos, stand, version }),
    );
  }

  /** Null has a new room painted, which costs money. */
  start(shoot: Shoot, sceneId: string | null): Promise<unknown> {
    return this.act(shoot, 'start', { sceneId });
  }

  again(shoot: Shoot, role: ShotRole, photoId: string | null): Promise<unknown> {
    return this.act(shoot, 'pictures', { role, photoId });
  }

  decide(
    shoot: Shoot,
    picture: ShootPicture,
    decision: 'approval' | 'rejection',
  ): Promise<unknown> {
    return this.act(shoot, `pictures/${picture.id}/${decision}`);
  }

  act(shoot: Shoot, action: string, more: object = {}): Promise<unknown> {
    const { version } = shoot;
    return firstValueFrom(
      this.http.post(`/api/studio/shoots/${shoot.id}/${action}`, { ...more, version }),
    );
  }
}
