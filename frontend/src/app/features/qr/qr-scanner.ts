import {
  Component,
  DestroyRef,
  ElementRef,
  afterNextRender,
  inject,
  output,
  signal,
  viewChild,
} from '@angular/core';
import type jsQR from 'jsqr';
import { TranslatePipe, t } from '../../shared/i18n/i18n';

const SCAN_INTERVAL_MS = 120;
/** Enough detail for a small label, and small enough to decode several times a second. */
const MAX_FRAME_SIDE = 800;
const MAX_PHOTO_SIDE = 1600;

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
    <div class="viewport" [hidden]="!live()">
      <video #video muted playsinline [attr.aria-label]="'Camera picture' | t"></video>
      <span class="frame"></span>
    </div>
    @if (live()) {
      <p class="muted" role="status">{{ 'Hold the QR code inside the frame.' | t }}</p>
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

  private readonly video = viewChild.required<ElementRef<HTMLVideoElement>>('video');
  private readonly canvas = document.createElement('canvas');
  private stream: MediaStream | null = null;
  private timer: ReturnType<typeof setTimeout> | undefined;
  private finished = false;

  constructor() {
    afterNextRender(() => void this.start());
    inject(DestroyRef).onDestroy(() => this.stop());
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
      const text = await this.decode(picture, picture.width, picture.height, MAX_PHOTO_SIDE);
      picture.close();
      if (text) {
        this.finish(text);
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
    // Browsers only offer the camera on https and on localhost.
    if (!navigator.mediaDevices?.getUserMedia) {
      this.problem.set(
        t('The camera only works over a secure (https) address. Use a photo instead.'),
      );
      return;
    }
    try {
      const stream = await navigator.mediaDevices.getUserMedia({
        video: { facingMode: 'environment', width: { ideal: 1280 }, height: { ideal: 1280 } },
      });
      if (this.finished) {
        stream.getTracks().forEach((track) => track.stop());
        return;
      }
      this.stream = stream;
      const video = this.video().nativeElement;
      video.srcObject = stream;
      await video.play();
      this.live.set(true);
      this.scheduleScan();
    } catch (error) {
      if (this.finished) {
        return;
      }
      this.stopCamera();
      const denied = error instanceof DOMException && error.name === 'NotAllowedError';
      this.problem.set(
        denied
          ? t('The browser blocked the camera. Allow it in the site settings, or use a photo.')
          : t('No camera is available. Use a photo instead.'),
      );
    }
  }

  private scheduleScan(): void {
    this.timer = setTimeout(() => void this.scanFrame(), SCAN_INTERVAL_MS);
  }

  private async scanFrame(): Promise<void> {
    const video = this.video().nativeElement;
    const text = video.videoWidth
      ? await this.decode(video, video.videoWidth, video.videoHeight, MAX_FRAME_SIDE)
      : null;
    if (this.finished) {
      return;
    }
    if (text) {
      this.finish(text);
    } else {
      this.scheduleScan();
    }
  }

  private async decode(
    source: CanvasImageSource,
    width: number,
    height: number,
    maxSide: number,
  ): Promise<string | null> {
    const scale = Math.min(1, maxSide / Math.max(width, height));
    this.canvas.width = Math.round(width * scale);
    this.canvas.height = Math.round(height * scale);
    const context = this.canvas.getContext('2d', { willReadFrequently: true })!;
    context.drawImage(source, 0, 0, this.canvas.width, this.canvas.height);
    const pixels = context.getImageData(0, 0, this.canvas.width, this.canvas.height);
    const read = await loadDecoder();
    return read(pixels.data, pixels.width, pixels.height)?.data || null;
  }

  private finish(text: string): void {
    if (!this.finished) {
      this.stop();
      this.scanned.emit(text);
    }
  }

  private stop(): void {
    this.finished = true;
    clearTimeout(this.timer);
    this.stopCamera();
  }

  private stopCamera(): void {
    this.stream?.getTracks().forEach((track) => track.stop());
    this.stream = null;
    this.live.set(false);
  }
}

/** The decoder is only downloaded once someone scans. */
async function loadDecoder(): Promise<typeof jsQR> {
  return (await import('jsqr')).default;
}
