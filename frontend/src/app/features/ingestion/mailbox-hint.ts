import { Component, input } from '@angular/core';
import { LocalDatePipe, TranslatePipe } from '../../shared/i18n/i18n';
import { Analyst, IGNORED, Mailbox } from './ingestion.api';

/** Tells the owner where to forward the email of a purchase, and why one was ignored. */
@Component({
  selector: 'cv-mailbox-hint',
  imports: [LocalDatePipe, TranslatePipe],
  template: `
    <h3>{{ 'Or forward the email of a purchase' | t }}</h3>
    @if (mailbox().available) {
      <p>
        {{ 'Forward it to' | t }} <strong class="address">{{ mailbox().address }}</strong>
      </p>
      <p class="muted">
        {{
          'It becomes a draft here, with its pictures and PDF files. Nothing is registered until you check it.'
            | t
        }}
        @if (analyst().available) {
          {{
            '{0} reads the text and the attachments as soon as the email arrives.'
              | t: analyst().name
          }}
        }
        {{
          'Only emails from these senders are read: {0}' | t: mailbox().approvedSenders.join(', ')
        }}
      </p>
      @if (mailbox().ignored.length) {
        <p>{{ 'Recently ignored:' | t }}</p>
        <ul>
          @for (email of mailbox().ignored; track $index) {
            <li>
              {{ email.sender ?? ('Unknown sender' | t) }}, {{ email.receivedAt | date: 'medium' }}:
              {{ reasons[email.reason] }}
            </li>
          }
        </ul>
      }
    } @else {
      <p class="muted">
        {{
          'Not set up yet: the vault needs an account with a service that receives emails. The deployment guide explains how.'
            | t
        }}
      </p>
    }
  `,
  styles: `
    :host {
      display: block;
      overflow-wrap: anywhere;
    }
    p {
      margin: 0.25rem 0 0;
      max-width: 65ch;
    }
    .address {
      user-select: all;
    }
    ul {
      margin: 0.25rem 0 0;
      padding: 0;
      list-style: none;
    }
  `,
})
export class MailboxHint {
  readonly mailbox = input.required<Mailbox>();
  readonly analyst = input.required<Analyst>();
  protected readonly reasons = IGNORED;
}
