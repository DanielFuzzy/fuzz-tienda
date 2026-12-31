import { httpResource } from '@angular/common/http';
import { Component } from '@angular/core';
import { describeError } from '../../core/api/problem';
import { Phrase, TranslatePipe, text } from '../../shared/i18n/i18n';

interface Emails {
  accountEmails: boolean;
  orderEmails: boolean;
  previews: string[];
}

type About = 'account' | 'order' | 'offer';

/** What each email is, by the name the backend gives its preview. */
const NAMES: Readonly<Record<string, { label: Phrase; about: About }>> = {
  welcome: { label: text('Welcome, with the link to confirm the email'), about: 'account' },
  'welcome-google': { label: text('Welcome, for a Google account'), about: 'account' },
  'confirm-address': { label: text('A new link to confirm the email'), about: 'account' },
  'reset-password': { label: text('Forgotten password'), about: 'account' },
  'password-changed': { label: text('The password was changed'), about: 'account' },
  'admin-granted': { label: text('A new admin'), about: 'account' },
  'account-deleted': { label: text('The account was deleted'), about: 'account' },
  'order-placed': { label: text('Order received, payment awaited'), about: 'order' },
  'order-placed-paid': { label: text('Order received and paid'), about: 'order' },
  'payment-received': { label: text('Payment received'), about: 'order' },
  'order-shipped': { label: text('Order shipped'), about: 'order' },
  'order-cancelled': { label: text('Order cancelled'), about: 'order' },
  'new-order': { label: text('New order, to the shop'), about: 'order' },
  'offer-received': { label: text('New offer, to the shop'), about: 'offer' },
  'offer-accepted': { label: text('Offer accepted'), about: 'offer' },
  'offer-declined': { label: text('Offer declined'), about: 'offer' },
  'offer-countered': { label: text('The shop proposes a price'), about: 'offer' },
  'counter-taken': { label: text('The client took your price, to the shop'), about: 'offer' },
};

/**
 * For admins: every email of the shop with made-up contents, in Spanish and English, and whether
 * emails go out yet. Each opens in a tab of its own, as a mail program would show it.
 */
@Component({
  selector: 'cv-emails-page',
  imports: [TranslatePipe],
  template: `
    <div class="page-head">
      <div>
        <h1>{{ 'Emails' | t }}</h1>
        <p class="muted">{{ 'What the shop sends to people, here with made-up contents.' | t }}</p>
      </div>
    </div>

    @if (emails.error(); as problem) {
      <p class="notice error" role="alert">{{ describeError(problem) }}</p>
    } @else if (emails.value(); as emails) {
      @if (emails.accountEmails) {
        <p class="notice" role="status">{{ 'Emails go out.' | t }}</p>
      } @else {
        <p class="notice" role="status">
          {{
            'Emails don’t go out yet. Until the mail service and a sender are set up, they are only written to the log.'
              | t
          }}
        </p>
      }
      <h2>{{ 'Accounts' | t }}</h2>
      <ul class="emails">
        @for (name of about(emails.previews, 'account'); track name) {
          <li>
            <span>{{ label(name) | t }}</span>
            <span class="open">
              <a [href]="address(name, 'es')" target="_blank" rel="noopener">Español</a>
              <a [href]="address(name, 'en')" target="_blank" rel="noopener">English</a>
              <a [href]="address(name, 'es', true)" target="_blank" rel="noopener">{{
                'Text' | t
              }}</a>
            </span>
          </li>
        }
      </ul>
      <h2>{{ 'Orders' | t }}</h2>
      <p class="muted">
        {{ 'They go out when somebody pays online, and when you mark an order as shipped.' | t }}
      </p>
      <ul class="emails">
        @for (name of about(emails.previews, 'order'); track name) {
          <li>
            <span>{{ label(name) | t }}</span>
            <span class="open">
              <a [href]="address(name, 'es')" target="_blank" rel="noopener">Español</a>
              <a [href]="address(name, 'en')" target="_blank" rel="noopener">English</a>
              <a [href]="address(name, 'es', true)" target="_blank" rel="noopener">{{
                'Text' | t
              }}</a>
            </span>
          </li>
        }
      </ul>
      <h2>{{ 'Offers' | t }}</h2>
      <p class="muted">
        {{ 'They go out when clients make offers, and when the shop answers them.' | t }}
      </p>
      <ul class="emails">
        @for (name of about(emails.previews, 'offer'); track name) {
          <li>
            <span>{{ label(name) | t }}</span>
            <span class="open">
              <a [href]="address(name, 'es')" target="_blank" rel="noopener">Español</a>
              <a [href]="address(name, 'en')" target="_blank" rel="noopener">English</a>
              <a [href]="address(name, 'es', true)" target="_blank" rel="noopener">{{
                'Text' | t
              }}</a>
            </span>
          </li>
        }
      </ul>
    } @else {
      <p class="muted" role="status">{{ 'Loading…' | t }}</p>
    }
  `,
  styles: `
    h2 {
      margin: 1.5rem 0 0.75rem;
      font-size: 1.15rem;
    }
    .emails {
      display: grid;
      gap: 0.5rem;
      margin: 0;
      padding: 0;
      list-style: none;
    }
    .emails li {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      justify-content: space-between;
      gap: 0.75rem;
      padding: 0.75rem 1rem;
      border-radius: var(--radius);
      background: var(--surface);
    }
    .open {
      display: flex;
      gap: 1rem;
    }
  `,
})
export class EmailsPage {
  protected readonly describeError = describeError;
  protected readonly emails = httpResource<Emails>(() => '/api/emails');

  protected about(names: string[], about: About): string[] {
    return names.filter((name) => (NAMES[name]?.about ?? 'account') === about);
  }

  protected label(name: string): Phrase {
    return NAMES[name]?.label ?? text('Email');
  }

  protected address(name: string, language: 'es' | 'en', plain = false): string {
    const path = `/api/emails/previews/${encodeURIComponent(name)}${plain ? '/text' : ''}`;
    return `${path}?language=${language}`;
  }
}
