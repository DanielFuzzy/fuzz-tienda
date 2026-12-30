import {
  Component,
  computed,
  effect,
  inject,
  input,
  linkedSignal,
  signal,
  untracked,
} from '@angular/core';
import { describeError } from '../../core/api/problem';
import { FromServerPipe, LocalDatePipe, TranslatePipe, t } from '../../shared/i18n/i18n';
import { MediaItem } from '../media/media.api';
import {
  CymbalShoots,
  SHOOT_STATUS,
  SHOOT_STYLES,
  SHOT_ROLES,
  STANDS,
  Scene,
  Shoot,
  ShootAngle,
  ShootPicture,
  ShootStyle,
  ShootsApi,
  ShotRole,
  Stand,
  sceneOf,
} from './shoots.api';
import { VIEW_NAMES } from './studio.api';

const POLL_MILLISECONDS = 3000;
/** Stands for a room that doesn't exist yet. */
const PAINT = 'PAINT';
const working = (shoot: Shoot) => shoot.status === 'QUEUED' || shoot.status === 'GENERATING';

/**
 * Photoshoots of one cymbal: its real photos in a room without it. Only the room can be painted by
 * an AI, and visitors see nothing before the owner has published it.
 */
@Component({
  selector: 'cv-cymbal-shoots',
  imports: [FromServerPipe, LocalDatePipe, TranslatePipe],
  templateUrl: './cymbal-shoots.html',
  styleUrl: './cymbal-shoots.scss',
})
export class CymbalPhotoshoots {
  private readonly api = inject(ShootsApi);

  readonly cymbalId = input.required<string>();
  readonly media = input.required<MediaItem[]>();
  readonly readOnly = input(false);
  /** Rises when a cut-out was accepted, which can be used here from then on. */
  readonly cutOuts = input(0);

  protected readonly styles = SHOOT_STYLES;
  protected readonly styleCodes = Object.keys(SHOOT_STYLES) as ShootStyle[];
  protected readonly roles = SHOT_ROLES;
  protected readonly roleCodes = Object.keys(SHOT_ROLES) as ShotRole[];
  protected readonly stands = STANDS;
  protected readonly standCodes = Object.keys(STANDS) as Stand[];
  protected readonly statuses = SHOOT_STATUS;
  protected readonly views = VIEW_NAMES;
  protected readonly working = working;
  protected readonly sceneOf = sceneOf;
  protected readonly paint = PAINT;

  protected readonly state = signal<CymbalShoots | null>(null);
  private readonly scenes = signal<Scene[]>([]);
  protected readonly error = signal<string | null>(null);
  protected readonly busy = signal(false);
  protected readonly planning = signal(false);
  private lastRefresh = 0;

  protected readonly current = computed(() =>
    this.state()?.shoots.find((shoot) => shoot.status !== 'CANCELLED'),
  );
  protected readonly earlier = computed(
    () =>
      this.state()?.shoots.filter(
        (shoot) => shoot !== this.current() && shoot.pictures.some((each) => each.small),
      ) ?? [],
  );
  /** Rooms of the style of this photoshoot. */
  protected readonly rooms = computed(() =>
    this.scenes().filter((scene) => scene.style === this.current()?.style),
  );
  /** Something that costs money is never chosen by itself. */
  protected readonly room = linkedSignal<Scene[], string | null>({
    source: this.rooms,
    computation: (rooms, before) =>
      before?.value === PAINT || rooms.some((each) => each.id === before?.value)
        ? before!.value
        : (rooms.at(0)?.id ?? null),
  });

  constructor() {
    effect(() => {
      this.cymbalId();
      this.media();
      this.cutOuts();
      untracked(() => this.load());
    });
    effect((onCleanup) => {
      if (this.state()?.shoots.some(working)) {
        const timer = setInterval(() => void this.poll(), POLL_MILLISECONDS);
        onCleanup(() => clearInterval(timer));
      }
    });
  }

  protected photosFor(role: ShotRole) {
    return this.state()?.photos.filter((photo) => photo.roles.includes(role)) ?? [];
  }

  /** The latest version for each purpose. */
  protected latest(shoot: Shoot): ShootPicture[] {
    return this.roleCodes.flatMap((role) =>
      shoot.pictures
        .filter((each) => each.role === role && each.status !== 'NOT_AVAILABLE')
        .sort((a, b) => b.number - a.number)
        .slice(0, 1),
    );
  }

  protected before(shoot: Shoot, picture: ShootPicture): ShootPicture[] {
    return shoot.pictures
      .filter((each) => each.role === picture.role && each !== picture && each.small)
      .sort((a, b) => b.number - a.number);
  }

  protected missing(shoot: Shoot): ShotRole[] {
    return this.roleCodes.filter(
      (role) =>
        !shoot.pictures.some((each) => each.role === role && each.status !== 'NOT_AVAILABLE'),
    );
  }

  /** What the owner should know before a photo is shown as if it was being played. */
  protected doubts(
    angle: ShootAngle | null | undefined,
    { stand, lightMatches }: { stand?: Stand | null; lightMatches?: boolean } = {},
  ): string[] {
    if (!angle) {
      return [];
    }
    const found: string[] = [];
    if (angle.fit === 'POOR') {
      found.push(
        t(
          'A better angle is missing: this photo was taken from almost straight above. Take one from the side, at about 40°, with the bell and the whole top in sight.',
        ),
      );
    } else if (angle.fit === 'CLOSE') {
      found.push(
        t(
          'This photo was taken from quite high above ({0}°). One from the side, at about 40°, would look more natural.',
          angle.elevation,
        ),
      );
    }
    if (!angle.holeFound) {
      found.push(t('The hole in the middle was not found, so no stand can be shown.'));
    } else if (stand === 'NONE') {
      found.push(t('No stand is shown, because it would not fit this photo.'));
    }
    if (lightMatches === false) {
      found.push(t('The light of this photo does not suit this studio. Compare it with another.'));
    }
    return found;
  }

  protected angleOf(photoId: string): ShootAngle | null {
    return this.state()?.photos.find((photo) => photo.id === photoId)?.angle ?? null;
  }

  protected hasApproved(shoot: Shoot): boolean {
    return shoot.pictures.some((each) => each.status === 'APPROVED');
  }

  protected chosenPhoto(shoot: Shoot, role: ShotRole): string {
    return shoot.pictures.find((each) => each.role === role)?.photoId ?? '';
  }

  protected plan(style: ShootStyle): Promise<void> {
    return this.run(async () => {
      await this.api.plan(this.cymbalId(), style);
      this.planning.set(false);
    });
  }

  protected choosePhoto(shoot: Shoot, role: ShotRole, photoId: string): Promise<void> {
    const photos: Partial<Record<ShotRole, string>> = {};
    for (const each of this.roleCodes) {
      const photo = each === role ? photoId : this.chosenPhoto(shoot, each);
      if (photo) {
        photos[each] = photo;
      }
    }
    return this.run(() => this.api.replan(shoot, photos, shoot.stand));
  }

  protected chooseStand(shoot: Shoot, stand: string): Promise<void> {
    const photos = Object.fromEntries(
      shoot.pictures.filter((each) => each.photoId).map((each) => [each.role, each.photoId!]),
    );
    return this.run(() => this.api.replan(shoot, photos, stand as Stand));
  }

  protected upload(shoot: Shoot, field: HTMLInputElement): Promise<void> {
    const file = field.files?.[0];
    field.value = '';
    return file
      ? this.run(async () => {
          const { id } = await this.api.addScene(shoot.style, file);
          this.scenes.set(await this.api.scenes());
          this.room.set(id);
        })
      : Promise.resolve();
  }

  protected start(shoot: Shoot): Promise<void> {
    const room = this.room();
    return this.run(async () => {
      await this.api.start(shoot, room === PAINT ? null : room);
      // Trying again must not pay for another room by itself.
      this.room.set(null);
    });
  }

  protected decide(
    shoot: Shoot,
    picture: ShootPicture,
    decision: 'approval' | 'rejection',
  ): Promise<void> {
    return this.run(() => this.api.decide(shoot, picture, decision));
  }

  protected again(shoot: Shoot, role: ShotRole, photoId: string | null): Promise<void> {
    return this.run(() => this.api.again(shoot, role, photoId));
  }

  protected act(shoot: Shoot, action: 'cancellation' | 'publication' | 'withdrawal') {
    return this.run(() => this.api.act(shoot, action));
  }

  protected refreshLinks(): void {
    if (Date.now() - this.lastRefresh > 30_000) {
      this.lastRefresh = Date.now();
      void this.load();
    }
  }

  private async load(): Promise<void> {
    const cymbal = this.cymbalId();
    try {
      const [state, scenes] = await Promise.all([this.api.load(cymbal), this.api.scenes()]);
      if (cymbal === this.cymbalId()) {
        this.state.set(state);
        this.scenes.set(scenes);
      }
    } catch (error) {
      this.error.set(describeError(error));
    }
  }

  /** New links would load every picture again, so only a new state counts. */
  private async poll(): Promise<void> {
    const cymbal = this.cymbalId();
    const states = (state: CymbalShoots | null) =>
      state?.shoots.map((shoot) => shoot.id + shoot.version).join();
    const fresh = await this.api.load(cymbal).catch(() => null);
    if (fresh && cymbal === this.cymbalId() && states(fresh) !== states(this.state())) {
      // A newly painted room belongs to the list too.
      const scenes = await this.api.scenes().catch(() => this.scenes());
      this.scenes.set(scenes);
      this.state.set(fresh);
    }
  }

  private async run(action: () => Promise<unknown>): Promise<void> {
    if (this.busy()) {
      return;
    }
    this.busy.set(true);
    this.error.set(null);
    try {
      await action();
    } catch (error) {
      this.error.set(describeError(error));
    }
    await this.load();
    this.busy.set(false);
  }
}
