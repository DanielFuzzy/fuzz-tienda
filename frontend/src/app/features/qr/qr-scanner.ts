import {
  Component,
  DestroyRef,
  ElementRef,
  afterNextRender,
  computed,
  inject,
  output,
  signal,
  viewChild,
} from '@angular/core';
import { Phrase, TranslatePipe, t } from '../../shared/i18n/i18n';
import { Area, Reading, areaOfFrame, areaOfPhoto, readCode } from './qr-decoder';

const SCAN_INTERVAL_MS = 120;
/** After this long without a code, advice helps more than patience. */
const ADVICE_AFTER_MS = 6000;
/** The most detail that phones offer at a steady rate. They choose the nearest size they have. */
const CAMERA_SIDE = 1920;

/**
 * Reads one QR code with the camera, from a photo, or typed by hand. It only reports the text and
 * never opens it: a scanned address belongs to whoever printed the code.
 */
@Component({
  selector: 'cv-qr-scanner',
  imports: [TranslatePipe],
  template: `
    @if (problem(); as message) {
      <p class="notice" role="status">{{ message }}</p>
    }
    @if (interrupted()) {
      <button type="button" class="button primary" (click)="restart()">
        {{ 'Start the camera again' | t }}
      </button>
    }
    <div class="viewport" [hidden]="!live()">
      <video #video muted playsinline [attr.aria-label]="'Camera picture' | t"></video>
      <span class="frame"></span>
    </div>
    @if (live()) {
      <p class="muted" role="status">{{ advice() | t }}</p>
    } @else if (!problem()) {
      <p class="muted" role="status">{{ 'Starting the camera…' | t }}</p>
    }
    <div class="actions">
      <label class="button photo">
        {{ 'Use a photo' | t }}
        <input type="file" accept="image/*" class="visually-hidden" (change)="readPhoto($event)" />
      </label>
      <button type="button" class="button" (click)="cancelled.emit()">{{ 'Cancel' | t }}</button>
    </div>
    <details>
      <summary>{{ 'Type the content instead' | t }}</summary>
      <form (submit)="$event.preventDefault(); submitTyped(typed.value)">
        <div class="field">
          <label for="typed-code">{{ 'Exact content of the code' | t }}</label>
          <input
            #typed
            id="typed-code"
            autocomplete="off"
            autocapitalize="off"
            spellcheck="false"
          />
        </div>
        <button class="button">{{ 'Use this content' | t }}</button>
      </form>
    </details>
    @if (camera(); as size) {
      <details class="camera">
        <summary>{{ 'About the camera' | t }}</summary>
        <p class="muted">
          {{
            'Picture: {0}. Looked at: {1}. Codes without readable text: {2}. Last look: {3} ms.'
              | t: size : looks() : unreadable() : lookTime()
          }}
        </p>
      </details>
    }
  `,
  styles: `
    :host {
      display: block;
      max-width: 26rem;
    }
    .viewport {
      position: relative;
      overflow: hidden;
      aspect-ratio: 1;
      border-radius: var(--radius);
      background: var(--vault);
    }
    .viewport[hidden] {
      display: none;
    }
    video {
      width: 100%;
      height: 100%;
      object-fit: cover;
    }
    .frame {
      position: absolute;
      inset: 18%;
      border: 3px solid var(--bronze-bright);
      border-radius: var(--radius);
    }
    .photo {
      cursor: pointer;
    }
    .photo:focus-within {
      outline: 3px solid var(--bronze-bright);
      outline-offset: 2px;
    }
    details {
      margin-top: 1rem;
    }
    summary {
      cursor: pointer;
      color: var(--bronze);
    }
    form {
      display: grid;
      justify-items: start;
      gap: 0.75rem;
      margin-top: 0.75rem;
    }
    .field {
      width: 100%;
    }
  `,
})
export class QrScanner {
  /** Emits the exact content once; the scanner then stops. */
  readonly scanned = output<string>();
  readonly cancelled = output<void>();

  protected readonly live = signal(false);
  protected readonly problem = signal<string | null>(null);
  /** The camera worked and stopped, or is busy, so another try makes sense. */
  protected readonly interrupted = signal(false);

  /** For finding out why a phone doesn't read a label. Never contains what a code says. */
  protected readonly camera = signal<string | null>(null);
  protected readonly looks = signal(0);
  protected readonly unreadable = signal(0);
  protected readonly lookTime = signal(0);
  private readonly slow = signal(false);
  protected readonly advice = computed<Phrase>(() => {
    if (this.unreadable()) {
      return 'There is a QR code, but its text can’t be read. Its maker may have stored special characters in an old way.';
    }
    return this.slow()
      ? 'Nothing read yet. Hold the phone 15 to 20 cm away until the code is sharp, in good light, or use a photo.'
      : 'Hold the QR code inside the frame.';
  });

  private readonly video = viewChild.required<ElementRef<HTMLVideoElement>>('video');
  private readonly canvas = document.createElement('canvas');
  private stream: MediaStream | null = null;
  private timer: ReturnType<typeof setTimeout> | undefined;
  private slowTimer: ReturnType<typeof setTimeout> | undefined;
  private finished = false;

  constructor() {
    afterNextRender(() => void this.start());
    // Phones pause or end the camera when the owner looks at another app.
    const returned = () => void this.resume();
    document.addEventListener('visibilitychange', returned);
    inject(DestroyRef).onDestroy(() => {
      document.removeEventListener('visibilitychange', returned);
      this.stop();
    });
  }

  protected restart(): Promise<void> {
    this.stopCamera();
    return this.start();
  }

  protected async readPhoto(event: Event): Promise<void> {
    const input = event.target as HTMLInputElement;
    const file = input.files?.[0];
    input.value = '';
    if (!file) {
      return;
    }
    try {
      const picture = await createImageBitmap(file);
      const reading = await this.read(picture, areaOfPhoto(picture.width, picture.height));
      picture.close();
      if (reading === 'unreadable') {
        this.problem.set(t('That photo has a QR code, but its text can’t be read.'));
      } else if (reading) {
        this.finish(reading.text);
      } else {
        this.problem.set(t('No QR code found in that photo. Try a closer, sharper one.'));
      }
    } catch {
      this.problem.set(t("That file can't be read as a photo."));
    }
  }

  protected submitTyped(text: string): void {
    if (text) {
      this.finish(text);
    }
  }

  private async start(): Promise<void> {
    this.problem.set(null);
    this.interrupted.set(false);
    // Browsers only offer the camera on https and on localhost.
    if (!navigator.mediaDevices?.getUserMedia) {
      this.problem.set(
        t('The camera only works over a secure (https) address. Use a photo instead.'),
      );
      return;
    }
    try {
      const stream = await navigator.mediaDevices.getUserMedia({
        video: {
          facingMode: 'environment',
          width: { ideal: CAMERA_SIDE },
          height: { ideal: CAMERA_SIDE },
        },
      });
      if (this.finished) {
        stream.getTracks().forEach((track) => track.stop());
        return;
      }
      this.stream = stream;
      const video = this.video().nativeElement;
      stream.getVideoTracks()[0]?.addEventListener('ended', () => this.cameraEnded(stream));
      video.srcObject = stream;
      // Safari only starts a silent video by itself, and the attribute alone doesn't make it silent.
      video.muted = true;
      await video.play();
      this.live.set(true);
      this.slow.set(false);
      this.slowTimer = setTimeout(() => this.slow.set(true), ADVICE_AFTER_MS);
      this.scheduleScan();
    } catch (error) {
      if (this.finished) {
        return;
      }
      this.stopCamera();
      const denied = error instanceof DOMException && error.name === 'NotAllowedError';
      const missing = error instanceof DOMException && error.name === 'NotFoundError';
      this.interrupted.set(!missing);
      this.problem.set(
        denied
          ? t('The browser blocked the camera. Allow it in the site settings, or use a photo.')
          : t('No camera is available. Use a photo instead.'),
      );
    }
  }

  /** Back from another app: goes on with the camera, or starts it anew if the phone has ended it. */
  private async resume(): Promise<void> {
    if (document.visibilityState !== 'visible' || this.finished || !this.stream) {
      return;
    }
    if (this.stream.getVideoTracks().some((track) => track.readyState === 'live')) {
      try {
        await this.video().nativeElement.play();
        return;
      } catch {
        // Starting anew is the only thing left to try.
      }
    }
    await this.restart();
  }

  private cameraEnded(stream: MediaStream): void {
    if (this.finished || this.stream !== stream || document.visibilityState !== 'visible') {
      return;
    }
    this.stopCamera();
    this.problem.set(t('The camera has stopped.'));
    this.interrupted.set(true);
  }

  private scheduleScan(): void {
    clearTimeout(this.timer);
    this.timer = setTimeout(() => void this.scanFrame(), SCAN_INTERVAL_MS);
  }

  private async scanFrame(): Promise<void> {
    const { nativeElement: video } = this.video();
    const { videoWidth: width, videoHeight: height } = video;
    if (width) {
      const started = performance.now();
      const reading = await this.read(video, areaOfFrame(width, height, this.looks()));
      if (this.finished) {
        return;
      }
      if (reading && reading !== 'unreadable') {
        this.finish(reading.text);
        return;
      }
      this.camera.set(`${width} × ${height}`);
      this.looks.update((count) => count + 1);
      this.lookTime.set(Math.round(performance.now() - started));
      if (reading) {
        this.unreadable.update((count) => count + 1);
      }
    }
    if (this.live()) {
      this.scheduleScan();
    }
  }

  private read(source: CanvasImageSource, { x, y, side, read }: Area): Promise<Reading> {
    this.canvas.width = read.width;
    this.canvas.height = read.height;
    const context = this.canvas.getContext('2d', { willReadFrequently: true })!;
    context.drawImage(source, x, y, side.width, side.height, 0, 0, read.width, read.height);
    return readCode(context.getImageData(0, 0, read.width, read.height));
  }

  private finish(text: string): void {
    if (!this.finished) {
      this.stop();
      this.scanned.emit(text);
    }
  }

  private stop(): void {
    this.finished = true;
    this.stopCamera();
  }

  private stopCamera(): void {
    clearTimeout(this.timer);
    clearTimeout(this.slowTimer);
    this.stream?.getTracks().forEach((track) => track.stop());
    this.stream = null;
    this.live.set(false);
  }
}
