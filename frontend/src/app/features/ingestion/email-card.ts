import { Component, computed, inject, input, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { LocalDatePipe, TranslatePipe } from '../../shared/i18n/i18n';
import { DELIVERY_FIELDS, FIELDS, IngestionApi, Proposal, PurchaseEmail } from './ingestion.api';
import { describeError } from '../../core/api/problem';

/** The forwarded email that a draft was made from, and whether its order is already known. */
@Component({
  selector: 'cv-email-card',
  imports: [LocalDatePipe, RouterLink, TranslatePipe],
  template: `
    <section class="panel" aria-labelledby="email-heading">
      <h2 id="email-heading">{{ email().subject ?? ('Email without a subject' | t) }}</h2>
      <p class="muted">
        {{ 'Forwarded by {0}, {1}' | t: email().sender : (email().receivedAt | date: 'medium') }}
        @if (email().orderNumber; as order) {
          · {{ 'Order number: {0}' | t: order }}
        }
      </p>
      @if (email().sameOrder.length) {
        <div class="notice">
          <p>
            {{
              'This order has arrived before. If it is about the same cymbal, discard this draft.'
                | t
            }}
          </p>
          <ul>
            @for (other of email().sameOrder; track other.draftId) {
              <li>
                <a
                  [routerLink]="
                    other.cymbalId ? ['/cymbals', other.cymbalId] : ['/register', other.draftId]
                  "
                  >{{ other.subject ?? ('Email without a subject' | t) }}</a>,
                {{
                  other.cymbalId
                    ? ('already registered' | t)
                    : ('draft from {0}' | t: (other.receivedAt | date: 'medium'))
                }}
                @if (other.cymbalId && news().length) {
                  <button
                    type="button"
                    class="button"
                    [disabled]="busy()"
                    (click)="apply(other.cymbalId)"
                  >
                    {{ 'Update its delivery with this email' | t }}
                  </button>
                }
              </li>
            }
          </ul>
          @if (news().length) {
            <p>
              {{ 'What it says about the delivery:' | t }}
              @for (each of news(); track each.id) {
                {{ fields[each.field] }}: {{ each.value }}{{ $last ? '.' : ', ' }}
              }
            </p>
          }
          @if (error(); as message) {
            <p class="notice error" role="alert">{{ message }}</p>
          }
        </div>
      }
      @if (email().leftOut) {
        <p>
          {{
            '{0} attachments are not here. Only pictures and PDF files up to 18 MB in total are kept.'
              | t: email().leftOut
          }}
        </p>
      }
    </section>
  `,
  styles: `
    .panel {
      margin-bottom: 1.25rem;
      overflow-wrap: anywhere;
    }
    p {
      margin: 0.25rem 0 0;
    }
    .notice {
      margin-top: 0.75rem;
    }
    ul {
      margin: 0.35rem 0 0;
      padding: 0;
      list-style: none;
    }
  `,
})
export class EmailCard {
  private readonly api = inject(IngestionApi);
  private readonly router = inject(Router);

  readonly draftId = input.required<string>();
  readonly email = input.required<PurchaseEmail>();
  readonly proposals = input<Proposal[]>([]);

  protected readonly fields = FIELDS;
  protected readonly news = computed(() =>
    this.proposals().filter((each) => DELIVERY_FIELDS.includes(each.field)),
  );
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);

  protected async apply(cymbalId: string): Promise<void> {
    this.busy.set(true);
    this.error.set(null);
    try {
      await this.api.applyNews(this.draftId(), cymbalId);
      await this.router.navigate(['/cymbals', cymbalId]);
    } catch (error) {
      this.error.set(describeError(error));
    }
    this.busy.set(false);
  }
}
