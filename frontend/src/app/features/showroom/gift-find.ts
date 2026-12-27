import { HttpClient } from '@angular/common/http';
import {
  Component,
  ElementRef,
  Injector,
  afterNextRender,
  computed,
  inject,
  input,
  output,
  signal,
  viewChild,
} from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { describeError, problemCode } from '../../core/api/problem';
import { LocalDatePipe, TranslatePipe } from '../../shared/i18n/i18n';
import { GIFTS, Gift, GiftClaim, giftPicture } from './gifts.api';

/**
 * A gift that lies in the column somebody looks into. Nothing happens until they pick it up, and
 * only the server decides whether there is still one for them.
 */
@Component({
  selector: 'cv-gift-find',
  imports: [LocalDatePipe, TranslatePipe],
  template: `
    @if (!gone()) {
      <button
        #object
        type="button"
        class="object"
        [class.found]="gift().claim"
        [style.left.%]="22 + gift().placement.x * 56"
        [style.--size]="gift().placement.size"
        [attr.aria-label]="
          (gift().claim ? 'Your gift: {0}' : 'Something small lies here. Pick it up')
            | t: gift().name
        "
        [disabled]="busy()"
        (click)="pickUp()"
      >
        <img
          [src]="picture()"
          alt=""
          draggable="false"
          [style.transform]="'scaleY(0.8) rotate(' + gift().placement.angle + 'deg)'"
        />
      </button>
    }
    @if (message(); as kind) {
      <section class="message" [attr.aria-label]="'Gift' | t">
        <div role="status">
          @switch (kind) {
            @case ('gone') {
              <h3>{{ 'This gift is no longer available' | t }}</h3>
              <p>{{ 'Somebody was faster, or its time is over.' | t }}</p>
            }
            @case ('failed') {
              <p>{{ error() }}</p>
            }
            @default {
              <h3>
                {{
                  (kind === 'found' ? 'You found a gift: {0}!' : 'Your gift: {0}') | t: gift().name
                }}
              </h3>
              @if (gift().description; as text) {
                <p>{{ text }}</p>
              }
              @if (gift().claim; as claim) {
                <p>
                  @if (claim.heldUntil; as until) {
                    {{
                      'We keep it for you until {0}, and add it when you buy a cymbal.'
                        | t: (until | date: 'd MMM, HH:mm')
                    }}
                  } @else {
                    {{ 'It is confirmed and comes with your purchase.' | t }}
                  }
                </p>
                <p class="code">{{ claim.code }}</p>
                <p class="muted">
                  {{ 'Tell us this code when you write to us. One gift for each purchase.' | t }}
                </p>
              }
            }
          }
        </div>
        <button #close type="button" class="button" (click)="put()">{{ 'Close' | t }}</button>
      </section>
    }
  `,
  styles: `
    .object {
      position: absolute;
      z-index: 201;
      bottom: 5%;
      width: calc(clamp(3.75rem, 13cqw, 6rem) * var(--size));
      min-width: 2.75rem;
      aspect-ratio: 1;
      padding: 0;
      border: 0;
      border-radius: 50%;
      background: radial-gradient(closest-side, rgb(0 0 0 / 70%), transparent);
      transform: translateX(-50%);
      transition: transform 180ms ease-out;
    }
    .object:hover,
    .object:focus-visible {
      transform: translate(-50%, -8%);
    }
    .object img {
      display: block;
      width: 100%;
      height: 100%;
      object-fit: contain;
      filter: drop-shadow(0 0.3rem 0.35rem rgb(0 0 0 / 80%));
      animation: glint 4s ease-in-out infinite;
    }
    .object:hover img {
      filter: drop-shadow(0 0 0.7rem var(--violet-bright)) brightness(1.15);
    }
    .found img {
      animation: none;
    }
    .message {
      position: absolute;
      z-index: 202;
      left: 50%;
      top: 50%;
      display: grid;
      justify-items: center;
      gap: 0.9rem;
      width: min(25rem, calc(100% - 1.5rem));
      max-height: calc(100% - 1rem);
      padding: 1.25rem;
      overflow-y: auto;
      border: 1px solid var(--violet-bright);
      border-radius: 12px;
      background: rgb(13 17 24 / 96%);
      text-align: center;
      overflow-wrap: anywhere;
      transform: translate(-50%, -50%);
    }
    p {
      margin: 0.5rem 0 0;
    }
    .code {
      font-size: 1.5rem;
      font-weight: 750;
      letter-spacing: 0.06em;
      user-select: all;
    }
    @keyframes glint {
      0%,
      70%,
      100% {
        filter: drop-shadow(0 0.3rem 0.35rem rgb(0 0 0 / 80%));
      }
      85% {
        filter: drop-shadow(0 0 0.5rem rgb(255 255 255 / 55%)) brightness(1.2);
      }
    }
    @media (prefers-reduced-motion: reduce) {
      .object,
      .object img {
        animation: none;
        transition: none;
      }
    }
  `,
  host: { '(keydown.escape)': 'escape($event)' },
})
export class GiftFind {
  private readonly http = inject(HttpClient);
  private readonly injector = inject(Injector);

  readonly gift = input.required<Gift>();
  /** The server has kept one for this visitor. */
  readonly found = output<GiftClaim>();
  /** It can't be found any more, and the visitor has read that. */
  readonly missed = output();

  protected readonly picture = computed(() => giftPicture(this.gift()));
  protected readonly busy = signal(false);
  protected readonly gone = signal(false);
  protected readonly message = signal<'found' | 'own' | 'gone' | 'failed' | null>(null);
  protected readonly error = signal('');

  private readonly object = viewChild<ElementRef<HTMLElement>>('object');
  private readonly close = viewChild<ElementRef<HTMLElement>>('close');

  protected async pickUp(): Promise<void> {
    if (this.gift().claim) {
      this.say('own');
      return;
    }
    this.busy.set(true);
    try {
      const claim = await firstValueFrom(
        this.http.post<GiftClaim>(`${GIFTS}/${this.gift().id}/discover`, null),
      );
      this.found.emit(claim);
      this.say('found');
    } catch (error) {
      if (problemCode(error) === 'gift_unavailable') {
        this.gone.set(true);
        this.say('gone');
      } else {
        this.error.set(describeError(error));
        this.say('failed');
      }
    }
    this.busy.set(false);
  }

  protected put(): void {
    this.message.set(null);
    if (this.gone()) {
      this.missed.emit();
    } else {
      this.object()?.nativeElement.focus();
    }
  }

  /** Closes the message first. Without one, the page leads out of the column. */
  protected escape(event: Event): void {
    if (this.message()) {
      event.stopPropagation();
      this.put();
    }
  }

  private say(what: 'found' | 'own' | 'gone' | 'failed'): void {
    this.message.set(what);
    afterNextRender(() => this.close()?.nativeElement.focus(), { injector: this.injector });
  }
}
