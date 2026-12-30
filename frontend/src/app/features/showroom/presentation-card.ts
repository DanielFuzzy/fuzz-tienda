import {
  Component,
  DestroyRef,
  ElementRef,
  computed,
  effect,
  inject,
  input,
  linkedSignal,
  model,
  signal,
  untracked,
  viewChild,
} from '@angular/core';
import { Disc } from '../../shared/disc';
import { TranslatePipe } from '../../shared/i18n/i18n';
import { soundName } from '../sounds/sound-names';
import { CONTACT, Drumstick } from './drumstick';
import { Lie, hinge, pivot, toPicture } from './lie';
import { ShopSounds } from './shop-sounds';
import {
  ExhibitDetail,
  ExhibitSound,
  layerOf,
  nameOf,
  photoOf,
  sideOf,
  soundOf,
} from './showroom.api';

export type Mode = 'PHOTOS' | 'SOUND';
type State = 'IDLE' | 'LOADING' | 'PLAYING' | 'PAUSED' | 'FAILED';

const WOBBLE = 2000;
/** How far it tilts, in degrees. More would look like rubber. Hi-hats lie on each other. */
const TILT = 2.4;
const TILT_OF_HI_HATS = 0.9;
const SWINGS = 8;
const BARS = 80;

/**
 * The large picture of a cymbal. With approved recordings, the same card also plays them: the
 * cymbal of the picture is struck where the recording was made.
 */
@Component({
  selector: 'cv-presentation-card',
  imports: [Disc, Drumstick, TranslatePipe],
  templateUrl: './presentation-card.html',
  styleUrl: './presentation-card.scss',
  host: { '[class.full]': 'full()', '(document:keydown.escape)': 'full.set(false)' },
})
export class PresentationCard {
  private readonly shop = inject(ShopSounds);

  readonly detail = input.required<ExhibitDetail>();
  readonly pictures = input.required<{ large: string; label: string }[]>();
  readonly index = model.required<number>();
  readonly mode = model.required<Mode>();

  protected readonly soundName = soundName;
  protected readonly full = signal(false);
  protected readonly one = computed(() => this.detail().exhibit);
  protected readonly name = computed(() => nameOf(this.one()));
  protected readonly picture = computed(() => this.pictures().at(this.index()));
  protected readonly sounds = computed(() => this.detail().sounds);
  protected readonly listening = computed(
    () => this.mode() === 'SOUND' && this.sounds().length > 0,
  );

  /** What is struck. Without a picture of the cymbal alone, nothing moves and nothing is marked. */
  protected readonly scene = computed(() => {
    const { exhibit, stage } = this.detail();
    if (stage) {
      return {
        room: layerOf(exhibit.id, stage.photo, 'stage'),
        cymbal: layerOf(exhibit.id, stage.photo, 'cymbal'),
        mount: stage.rim?.held ? layerOf(exhibit.id, stage.photo, 'mount') : null,
        still: null,
        box: stage,
      };
    }
    if (exhibit.cutOut) {
      const box: Lie = { x: 0.1, y: 0.15, width: 0.8, height: 0.64, rim: null };
      const cymbal = sideOf(exhibit.id, 'front');
      return { room: null, cymbal, mount: null, still: null, box };
    }
    const photo = exhibit.photo && photoOf(exhibit.id, exhibit.photo);
    return { room: null, cymbal: null, mount: null, still: photo, box: null };
  });
  /** What a stick can strike, and where that is in the picture. */
  protected readonly marks = computed(() => {
    const { box } = this.scene();
    return this.sounds().flatMap((sound) =>
      box && sound.x !== null ? [{ sound, ...toPicture(box, { x: sound.x, y: sound.y! }) }] : [],
    );
  });
  protected readonly target = computed(() =>
    this.marks().find(({ sound }) => sound === this.chosen()),
  );
  /** It is held at its hole, so it moves around that. */
  protected readonly held = computed(() => {
    const { box } = this.scene();
    const { x, y } = box ? pivot(box) : { x: 0.5, y: 0.5 };
    return `${100 * x}% ${100 * y}%`;
  });

  protected readonly chosen = linkedSignal<ExhibitSound[], ExhibitSound | undefined>({
    source: this.sounds,
    computation: (sounds) => sounds[0],
  });
  protected readonly state = signal<State>('IDLE');
  protected readonly elapsed = signal(0);
  protected readonly progress = computed(() => {
    const seconds = this.chosen()?.seconds;
    return seconds ? Math.min(1, this.elapsed() / seconds) : 0;
  });
  /** Quiet parts still show a line. */
  protected readonly bars = computed(() => {
    const peaks = this.chosen()?.peaks ?? [];
    const each = Math.max(1, Math.ceil(peaks.length / BARS));
    const loudest = Math.max(1, ...peaks);
    return Array.from({ length: Math.ceil(peaks.length / each) }, (_, i) => {
      const most = Math.max(...peaks.slice(i * each, (i + 1) * each));
      return Math.max(4, (100 * most) / loudest);
    });
  });

  private readonly cymbal = viewChild<ElementRef<HTMLElement>>('cymbal');
  private readonly stick = viewChild(Drumstick);
  /** Of the latest strike. They belong to the sound: it pauses, they pause. */
  private moving: Animation[] = [];
  private player: HTMLAudioElement | null = null;
  /** For the present player only. Set together with it. */
  private failed: (() => void) | undefined;

  /** To the right of its point a name hides less of the logo, where the picture is wide enough. */
  protected fitsBeside(x: number, name: string): boolean {
    return x < 0.92 - 0.0215 * name.length;
  }

  constructor() {
    // Another cymbal or the photos: nothing goes on playing.
    effect(() => {
      this.sounds();
      this.listening();
      untracked(() => this.stop());
    });
    inject(DestroyRef).onDestroy(() => this.stop());
  }

  protected step(by: number): void {
    const { length } = this.pictures();
    this.index.set((this.index() + by + length) % length);
  }

  protected choose(sound: ExhibitSound): void {
    this.chosen.set(sound);
    this.play();
  }

  protected toggle(): void {
    switch (this.state()) {
      case 'PLAYING':
        this.player!.pause();
        this.moving.forEach((each) => each.pause());
        this.state.set('PAUSED');
        break;
      case 'PAUSED':
        // It goes on ringing, so nothing is struck.
        this.state.set('PLAYING');
        this.moving.filter((each) => each.playState === 'paused').forEach((each) => each.play());
        this.player!.play().catch(this.failed);
        break;
      case 'LOADING':
        this.stop();
        break;
      default:
        this.play();
    }
  }

  /** Always from the start, as a cymbal is struck again. */
  protected play(): void {
    const sound = this.chosen();
    if (!sound) {
      return;
    }
    this.stop();
    this.shop.hush(true);
    const player = new Audio(soundOf(this.one().id, sound.id));
    this.player = player;
    const current = (action: () => void) => () => {
      if (this.player === player) {
        action();
      }
    };
    // Only what is really heard is struck. A slow connection comes before.
    player.onplaying = current(() => {
      if (this.state() === 'LOADING') {
        this.state.set('PLAYING');
        this.strike(sound);
      }
    });
    player.ontimeupdate = current(() => this.elapsed.set(player.currentTime));
    player.onended = current(() => {
      this.stop();
      this.elapsed.set(sound.seconds);
    });
    this.failed = current(() => {
      this.stop();
      this.state.set('FAILED');
    });
    player.onerror = this.failed;
    this.state.set('LOADING');
    player.play().catch(this.failed);
  }

  private stop(): void {
    const { player } = this;
    this.player = null;
    this.moving.forEach((each) => each.cancel());
    this.moving = [];
    this.state.set('IDLE');
    this.elapsed.set(0);
    if (player) {
      player.pause();
      // Lets go of a download that nobody waits for any more.
      player.removeAttribute('src');
      this.shop.hush(false);
    }
  }

  private strike(sound: ExhibitSound): void {
    const { box } = this.scene();
    if (!box || sound.x === null || matchMedia('(prefers-reduced-motion: reduce)').matches) {
      return;
    }
    const point = { x: sound.x, y: sound.y! };
    const line = hinge(box, point)
      .map((each) => each.toFixed(4))
      .join();
    // Near the rim it gives way, at the bell it hardly does.
    const far = Math.min(1, 0.35 + 1.5 * Math.hypot(point.x - 0.5, point.y - 0.5));
    const most = far * (this.one().type === 'HI_HAT' ? TILT_OF_HI_HATS : TILT);
    // It dips where it was hit, swings back, and comes to rest.
    const frames = Array.from({ length: SWINGS + 2 }, (_, i) => {
      const angle = i === 0 || i > SWINGS ? 0 : most * (-0.64) ** (i - 1);
      return {
        transform: `perspective(60rem) rotate3d(${line}, ${angle.toFixed(3)}deg)`,
        easing: 'ease-in-out',
      };
    });
    this.moving = [
      this.stick()?.strike(),
      this.cymbal()?.nativeElement.animate?.(frames, { duration: WOBBLE, delay: CONTACT }),
    ].filter((each) => !!each);
  }

  protected clock(seconds: number): string {
    const whole = Math.round(seconds);
    return `${Math.floor(whole / 60)}:${String(whole % 60).padStart(2, '0')}`;
  }
}
