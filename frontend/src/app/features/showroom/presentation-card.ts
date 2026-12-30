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
import { Drumstick } from './drumstick';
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

/** When the tip reaches the metal. A recording begins just before the sound does. */
const CONTACT = 60;
const SWING = 420;
const WOBBLE = 2200;
/** How far it tilts, in degrees. A real one on its stand moves about like this. */
const TILT = 5;
const SWINGS = 7;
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
        still: null,
        box: stage,
      };
    }
    if (exhibit.cutOut) {
      const box = { x: 0.1, y: 0.15, width: 0.8, height: 0.64 };
      return { room: null, cymbal: sideOf(exhibit.id, 'front'), still: null, box };
    }
    const photo = exhibit.photo && photoOf(exhibit.id, exhibit.photo);
    return { room: null, cymbal: null, still: photo, box: null };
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
  private readonly stick = viewChild<ElementRef<HTMLElement>>('stick');
  private player: HTMLAudioElement | null = null;
  /** For the present player only. Set together with it. */
  private failed: (() => void) | undefined;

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
        this.state.set('PAUSED');
        break;
      case 'PAUSED':
        // It goes on ringing, so nothing is struck.
        this.state.set('PLAYING');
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
    if (sound.x === null || matchMedia('(prefers-reduced-motion: reduce)').matches) {
      return;
    }
    this.stick()?.nativeElement.animate?.(
      [
        { transform: 'rotate(16deg)', opacity: 0 },
        { transform: 'rotate(10deg)', opacity: 1, offset: (0.4 * CONTACT) / SWING },
        { transform: 'rotate(0deg)', opacity: 1, offset: CONTACT / SWING, easing: 'ease-out' },
        { transform: 'rotate(9deg)', opacity: 1, offset: 0.6 },
        { transform: 'rotate(14deg)', opacity: 0 },
      ],
      { duration: SWING },
    );
    // It dips where it was hit, swings back, and comes to rest.
    const across = (sound.x - 0.5) * 2;
    const down = (sound.y! - 0.5) * 2;
    const frames = Array.from({ length: SWINGS + 2 }, (_, i) => {
      const angle = i === 0 || i > SWINGS ? 0 : TILT * (-0.62) ** (i - 1);
      return {
        transform: `perspective(60rem) rotateX(${-down * angle}deg) rotateY(${across * angle}deg)`,
      };
    });
    this.cymbal()?.nativeElement.animate?.(frames, {
      duration: WOBBLE,
      delay: CONTACT,
      easing: 'linear',
    });
  }

  protected clock(seconds: number): string {
    const whole = Math.round(seconds);
    return `${Math.floor(whole / 60)}:${String(whole % 60).padStart(2, '0')}`;
  }
}
