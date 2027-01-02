import { HttpClient } from '@angular/common/http';
import {
  Component,
  OnDestroy,
  computed,
  inject,
  input,
  model,
  output,
  signal,
} from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { describeError } from '../../core/api/problem';
import { TranslatePipe, t } from '../../shared/i18n/i18n';
import { MAX_SECONDS, VoiceRecorder, canRecord } from './voice-recorder';

const MAX_LENGTH = 4000;

/** What the owner wants the analyst to know about all photos of a scan, typed or spoken. */
@Component({
  selector: 'cv-scan-note',
  imports: [TranslatePipe],
  template: `
    <label [for]="fieldId()">{{ label() ?? ('Note for this scan (optional)' | t) }}</label>
    <div class="field">
      <textarea
        [id]="fieldId()"
        rows="3"
        [attr.aria-describedby]="fieldId() + '-hint'"
        [attr.maxlength]="maxLength"
        [value]="note()"
        [placeholder]="
          example() ?? ('For example: all from the seventies, and the big one weighs 2300 g' | t)
        "
        (focus)="touched.emit()"
        (input)="note.set($any($event.target).value)"
      ></textarea>
      @if (speaks()) {
        <button
          type="button"
          class="microphone"
          [class.recording]="phase() === 'recording'"
          [disabled]="phase() === 'asking' || phase() === 'writing'"
          [attr.aria-label]="(phase() === 'recording' ? 'Stop recording' : 'Speak the note') | t"
          [title]="(phase() === 'recording' ? 'Stop recording' : 'Speak the note') | t"
          (click)="press()"
        >
          <svg viewBox="0 0 24 24" aria-hidden="true">
            @if (phase() === 'recording') {
              <rect x="7" y="7" width="10" height="10" rx="1.5" />
            } @else {
              <rect x="9" y="3" width="6" height="11" rx="3" />
              <path d="M5.5 11.5a6.5 6.5 0 0 0 13 0M12 18v3M8.5 21h7" />
            }
          </svg>
        </button>
      }
    </div>
    <p [id]="fieldId() + '-hint'" class="muted">
      <span role="status">
        @switch (phase()) {
          @case ('asking') {
            {{ 'Allow the microphone in your browser' | t }}
          }
          @case ('recording') {
            {{ 'Listening… press again when you are done' | t }}
          }
          @case ('writing') {
            {{ 'Writing down what you said…' | t }}
          }
        }
      </span>
      @if (phase() === 'recording') {
        <span class="time">{{ time() }}</span>
      } @else if (phase() === 'idle') {
        {{
          hint() ??
            ("What the photos don't show. It counts for all of these cymbals, unless you say which one you mean."
              | t)
        }}
      }
    </p>
    @if (error(); as message) {
      <p class="problem" role="alert">{{ message }}</p>
    }
  `,
  styles: `
    :host {
      display: block;
      width: 100%;
      max-width: 44rem;
    }
    .field {
      position: relative;
      margin: 0.35rem 0;
    }
    textarea {
      display: block;
      width: 100%;
      padding-right: 3.75rem;
      resize: vertical;
    }
    .microphone {
      position: absolute;
      top: 0.4rem;
      right: 0.4rem;
      display: grid;
      place-items: center;
      width: 2.75rem;
      height: 2.75rem;
      padding: 0;
      border: 1px solid var(--bronze-bright);
      border-radius: 50%;
      background: var(--ground);
      color: var(--bronze-bright);
      cursor: pointer;
    }
    .microphone:disabled {
      opacity: 0.5;
      cursor: progress;
    }
    svg {
      width: 1.5rem;
      height: 1.5rem;
      fill: none;
      stroke: currentColor;
      stroke-width: 1.8;
      stroke-linecap: round;
    }
    .recording {
      border-color: var(--danger);
      color: var(--danger);
      animation: listen 1.6s ease-in-out infinite;
    }
    .recording svg {
      fill: currentColor;
    }
    @keyframes listen {
      50% {
        box-shadow: 0 0 0 5px color-mix(in srgb, var(--danger) 30%, transparent);
      }
    }
    @media (prefers-reduced-motion: reduce) {
      .recording {
        animation: none;
      }
    }
    p {
      margin: 0;
    }
    .time {
      font-variant-numeric: tabular-nums;
    }
    .problem {
      color: var(--danger);
    }
  `,
})
export class ScanNote implements OnDestroy {
  private readonly http = inject(HttpClient);

  readonly note = model('');
  /** For a note about something else than a scan. */
  readonly fieldId = input('scan-note');
  readonly label = input<string>();
  readonly example = input<string>();
  readonly hint = input<string>();
  /** Whether the provider can write down speech. */
  readonly listens = input(false);
  /** While somebody speaks, or the text is still on its way. */
  readonly busy = model(false);
  /** The owner has something to say. */
  readonly touched = output<void>();

  protected readonly maxLength = MAX_LENGTH;
  protected readonly speaks = computed(() => this.listens() && canRecord());
  protected readonly phase = signal<'idle' | 'asking' | 'recording' | 'writing'>('idle');
  protected readonly error = signal<string | null>(null);
  private readonly seconds = signal(0);
  protected readonly time = computed(
    () => `${Math.floor(this.seconds() / 60)}:${String(this.seconds() % 60).padStart(2, '0')}`,
  );

  private recorder: VoiceRecorder | null = null;
  private clock: ReturnType<typeof setInterval> | undefined;
  private gone = false;

  protected async press(): Promise<void> {
    if (this.phase() === 'recording') {
      await this.finish();
      return;
    }
    this.touched.emit();
    this.error.set(null);
    this.enter('asking');
    try {
      const recorder = await VoiceRecorder.start();
      if (this.gone) {
        recorder.cancel();
        return;
      }
      this.recorder = recorder;
    } catch (error) {
      this.error.set(
        error instanceof DOMException && error.name === 'NotAllowedError'
          ? t('The microphone is blocked. Allow it in the settings of your browser, or type')
          : t('No microphone could be used. Type the note instead'),
      );
      this.enter('idle');
      return;
    }
    this.seconds.set(0);
    this.enter('recording');
    this.clock = setInterval(() => {
      this.seconds.update((before) => before + 1);
      if (this.seconds() >= MAX_SECONDS) {
        void this.finish();
      }
    }, 1000);
  }

  private async finish(): Promise<void> {
    const recorder = this.recorder;
    if (!recorder) {
      return;
    }
    this.recorder = null;
    clearInterval(this.clock);
    this.enter('writing');
    try {
      const recording = await recorder.finish();
      const { text } = await firstValueFrom(
        this.http.post<{ text: string }>('/api/speech', recording),
      );
      this.add(text);
    } catch (error) {
      this.error.set(describeError(error));
    } finally {
      this.enter('idle');
    }
  }

  /** What was typed or said before stays. */
  private add(text: string): void {
    const all = [this.note().trimEnd(), text].filter(Boolean).join('\n');
    if (all.length > MAX_LENGTH) {
      this.error.set(t('The note is full. Its end was left out'));
    }
    this.note.set(all.slice(0, MAX_LENGTH));
  }

  private enter(phase: 'idle' | 'asking' | 'recording' | 'writing'): void {
    this.phase.set(phase);
    if (!this.gone) {
      this.busy.set(phase !== 'idle');
    }
  }

  ngOnDestroy(): void {
    this.gone = true;
    clearInterval(this.clock);
    this.recorder?.cancel();
    this.recorder = null;
  }
}
