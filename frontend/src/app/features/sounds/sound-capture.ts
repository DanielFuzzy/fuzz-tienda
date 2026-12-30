import { Component, DestroyRef, computed, inject, input, output, signal } from '@angular/core';
import { describeError } from '../../core/api/problem';
import { Phrase, TranslatePipe, t } from '../../shared/i18n/i18n';
import { MediaApi } from '../media/media.api';
import { Captured, Microphone } from './microphone';
import { SoundsApi } from './sounds.api';
import { canRecord } from '../ingestion/voice-recorder';

const REFUSED: Record<string, Phrase> = {
  NotAllowedError:
    'The browser may not use the microphone. Allow it in the settings of this page, or upload a file.',
  NotFoundError: 'No microphone was found. Connect one, or upload a file.',
  OverconstrainedError: 'This microphone is gone. Choose another one.',
  NotReadableError: 'Another program is using the microphone. Close it and try again.',
};
const FILES = 'audio/*,.wav,.flac,.aif,.aiff,.mp3,.m4a,.ogg,.opus,.webm';

/** Records one sound of a cymbal, or takes a file. Nothing is sent before the owner has heard it. */
@Component({
  selector: 'cv-sound-capture',
  imports: [TranslatePipe],
  template: `
    @if (captured(); as sound) {
      <div class="made">
        <audio
          controls
          [src]="address()"
          [attr.aria-label]="'Listen before you send it' | t"
        ></audio>
        @if (sending() !== null) {
          <p role="status">{{ 'Sending… {0} %' | t: sending() }}</p>
        } @else {
          <div class="actions">
            <button type="button" class="button primary" (click)="send(sound)">
              {{ (error() ? 'Send it again' : 'Use this recording') | t }}
            </button>
            @if (sound.device !== null) {
              <button type="button" class="button" (click)="discard(); start()">
                {{ 'Record again' | t }}
              </button>
            }
            <button type="button" class="text-button" (click)="discard()">
              {{ 'Discard' | t }}
            </button>
          </div>
        }
      </div>
    } @else if (microphone()) {
      <div class="running">
        <span class="dot" aria-hidden="true"></span>
        <strong role="timer">{{ seconds() }} s</strong>
        <span class="muted">{{ 'of {0} s at most' | t: mostSeconds() }}</span>
        <span class="meter" aria-hidden="true">
          <i [style.width.%]="100 * level()" [class.high]="level() > 0.9"></i>
        </span>
      </div>
      <p class="muted small">
        {{ 'Wait until the cymbal is completely silent, then stop.' | t }}
        @if (loudest() > 0.98) {
          <strong class="loud">{{ 'Too loud: the sound is being cut off.' | t }}</strong>
        }
      </p>
      <div class="actions">
        <button type="button" class="button primary" (click)="finish()">
          {{ 'Stop recording' | t }}
        </button>
        <button type="button" class="text-button" (click)="cancel()">{{ 'Discard' | t }}</button>
      </div>
    } @else {
      <div class="actions">
        @if (recordable) {
          <button
            type="button"
            class="button"
            [disabled]="starting()"
            [attr.aria-label]="'Record {0}' | t: name()"
            (click)="start()"
          >
            {{ 'Record' | t }}
          </button>
        }
        <label class="button">
          {{ 'Upload a file' | t }}
          <input
            type="file"
            class="visually-hidden"
            [accept]="files"
            [attr.aria-label]="'Upload a file for {0}' | t: name()"
            (change)="pick($any($event.target))"
          />
        </label>
        @if (inputs().length > 1) {
          <select
            [attr.aria-label]="'Microphone input' | t"
            (change)="input.set($any($event.target).value)"
          >
            @for (each of inputs(); track each.deviceId) {
              <option [value]="each.deviceId" [selected]="each.deviceId === input()">
                {{ each.label }}
              </option>
            }
          </select>
        }
      </div>
    }
    @if (error(); as message) {
      <p class="error" role="alert">{{ message }}</p>
    }
  `,
  styles: `
    audio {
      display: block;
      width: 100%;
      margin-bottom: 0.5rem;
    }
    label {
      cursor: pointer;
      &:focus-within {
        outline: 3px solid var(--bronze-bright);
        outline-offset: 2px;
      }
    }
    select {
      min-height: 2.75rem;
      max-width: 100%;
      padding: 0 0.6rem;
      border: 1px solid var(--field-line);
      border-radius: var(--radius);
      background: var(--surface);
    }
    .running {
      display: flex;
      flex-wrap: wrap;
      gap: 0.6rem;
      align-items: center;
    }
    .dot {
      width: 0.8rem;
      height: 0.8rem;
      border-radius: 50%;
      background: var(--high);
    }
    .meter {
      flex: 1 1 8rem;
      height: 0.6rem;
      overflow: hidden;
      border-radius: 99px;
      background: var(--raised);
      i {
        display: block;
        height: 100%;
        background: var(--good);
        &.high {
          background: var(--high);
        }
      }
    }
    .loud,
    .error {
      color: var(--danger);
    }
    p {
      margin: 0.5rem 0;
    }
  `,
})
export class SoundCapture {
  private readonly media = inject(MediaApi);
  private readonly api = inject(SoundsApi);

  readonly cymbalId = input.required<string>();
  readonly categoryId = input.required<string>();
  /** Of what is recorded, for those who can't see where the button is. */
  readonly name = input.required<string>();
  readonly mostSeconds = input.required<number>();
  readonly mostMegabytes = input.required<number>();
  readonly added = output<void>();

  protected readonly recordable = canRecord();
  protected readonly files = FILES;
  protected readonly microphone = signal<Microphone | null>(null);
  protected readonly starting = signal(false);
  protected readonly seconds = signal(0);
  protected readonly level = signal(0);
  protected readonly loudest = signal(0);
  protected readonly inputs = signal<MediaDeviceInfo[]>([]);
  protected readonly input = signal<string | null>(null);
  protected readonly captured = signal<Captured | null>(null);
  protected readonly address = signal<string | null>(null);
  protected readonly sending = signal<number | null>(null);
  protected readonly error = signal<string | null>(null);
  /** Already stored, when only the last step has failed. It is not sent twice. */
  private stored: string | null = null;
  private timer: ReturnType<typeof setInterval> | undefined;
  private gone = false;

  protected readonly tooLarge = computed(
    () => (this.captured()?.file.size ?? 0) > this.mostMegabytes() * 1_000_000,
  );

  constructor() {
    inject(DestroyRef).onDestroy(() => {
      this.gone = true;
      this.cancel();
      this.discard();
    });
  }

  protected async start(): Promise<void> {
    if (this.starting() || this.microphone()) {
      return;
    }
    this.starting.set(true);
    this.error.set(null);
    try {
      const microphone = await Microphone.start(this.input(), () => void this.interrupted());
      if (this.gone) {
        microphone.cancel();
        return;
      }
      this.microphone.set(microphone);
      this.seconds.set(0);
      this.loudest.set(0);
      const began = Date.now();
      this.timer = setInterval(() => {
        this.level.set(Math.min(1, microphone.level()));
        this.loudest.update((most) => Math.max(most, this.level()));
        this.seconds.set(Math.floor((Date.now() - began) / 1000));
        if (Date.now() - began >= (this.mostSeconds() - 1) * 1000) {
          void this.finish();
        }
      }, 100);
      const inputs = await Microphone.inputs().catch(() => []);
      this.inputs.set(inputs);
      this.input.set(inputs.find((each) => each.label === microphone.device)?.deviceId ?? null);
    } catch (problem) {
      const known = REFUSED[(problem as Error).name];
      this.error.set(t(known ?? 'The microphone did not start. Try again, or upload a file.'));
      this.input.set(null);
    } finally {
      this.starting.set(false);
    }
  }

  protected async finish(): Promise<void> {
    const microphone = this.microphone();
    if (!microphone) {
      return;
    }
    this.rest();
    this.keep(await microphone.finish(t('recording')));
  }

  private async interrupted(): Promise<void> {
    await this.finish();
    this.error.set(t('The microphone was disconnected. Listen to what is there, or record again.'));
  }

  protected cancel(): void {
    this.microphone()?.cancel();
    this.rest();
  }

  private rest(): void {
    clearInterval(this.timer);
    this.microphone.set(null);
    this.level.set(0);
  }

  protected pick(field: HTMLInputElement): void {
    const file = field.files?.[0];
    field.value = '';
    if (file) {
      this.keep({ file, device: null });
    }
  }

  private keep(captured: Captured): void {
    this.discard();
    if (this.gone) {
      return;
    }
    if (!captured.file.size) {
      this.error.set(t('Nothing was recorded. Try again.'));
      return;
    }
    this.captured.set(captured);
    if (this.tooLarge()) {
      this.captured.set(null);
      this.error.set(t('The file can be at most {0} MB', this.mostMegabytes()));
      return;
    }
    this.address.set(URL.createObjectURL(captured.file));
  }

  protected discard(): void {
    const address = this.address();
    if (address) {
      URL.revokeObjectURL(address);
    }
    this.address.set(null);
    this.captured.set(null);
    this.stored = null;
    this.error.set(null);
  }

  protected async send({ file, device }: Captured): Promise<void> {
    if (this.sending() !== null) {
      return;
    }
    this.sending.set(0);
    this.error.set(null);
    try {
      this.stored ??= await this.media.uploadRecording(this.cymbalId(), file, (percent) =>
        this.sending.set(percent),
      );
      await this.api.add(this.cymbalId(), {
        mediaId: this.stored,
        categoryId: this.categoryId(),
        captureMethod: device === null ? 'UPLOAD' : 'BROWSER_MICROPHONE',
        deviceLabel: device?.slice(0, 200) || null,
      });
      this.discard();
      this.added.emit();
    } catch (problem) {
      this.error.set(describeError(problem));
    } finally {
      this.sending.set(null);
    }
  }
}
