import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { EmailCard } from './email-card';
import { Mailbox, Proposal, PurchaseEmail } from './ingestion.api';
import { MailboxHint } from './mailbox-hint';

const MAILBOX: Mailbox = {
  available: true,
  address: 'purchases@vault.test',
  approvedSenders: ['ana@example.com', '@ebay.com'],
  ignored: [
    { sender: 'x@y.test', receivedAt: '2026-12-25T10:00:00Z', reason: 'SENDER_NOT_APPROVED' },
  ],
};
const EMAIL: PurchaseEmail = {
  sender: 'ana@example.com',
  subject: 'Fwd: Shipped',
  receivedAt: '2026-12-25T10:00:00Z',
  orderNumber: '14-12345-67890',
  leftOut: 0,
  sameOrder: [],
};

describe('emails of purchases', () => {
  beforeEach(() =>
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    }),
  );

  async function hint(mailbox: Mailbox, available: boolean): Promise<string> {
    const fixture = TestBed.createComponent(MailboxHint);
    fixture.componentRef.setInput('mailbox', mailbox);
    fixture.componentRef.setInput('analyst', { available, name: 'OpenAI' });
    await fixture.whenStable();
    return (fixture.nativeElement as HTMLElement).textContent;
  }

  async function card(email: PurchaseEmail, proposals: Proposal[] = []): Promise<HTMLElement> {
    const fixture = TestBed.createComponent(EmailCard);
    fixture.componentRef.setInput('draftId', 'd9');
    fixture.componentRef.setInput('email', email);
    fixture.componentRef.setInput('proposals', proposals);
    await fixture.whenStable();
    return fixture.nativeElement as HTMLElement;
  }

  it('says where to forward to, who reads it and what was ignored', async () => {
    const text = await hint(MAILBOX, true);
    expect(text).toContain('purchases@vault.test');
    expect(text).toContain('OpenAI reads the text');
    expect(text).toContain('ana@example.com, @ebay.com');
    expect(text).toMatch(/x@y\.test.*the sender is not on your list/s);
    expect(await hint(MAILBOX, false)).not.toContain('OpenAI');
  });

  it('says when it is not set up', async () => {
    const text = await hint(
      { available: false, address: null, approvedSenders: [], ignored: [] },
      true,
    );
    expect(text).toContain('Not set up yet');
    expect(text).not.toContain('Forward it to');
  });

  it('points to other emails about the same order', async () => {
    const other = { draftId: 'd1', subject: 'Order', receivedAt: EMAIL.receivedAt, cymbalId: null };
    expect((await card(EMAIL)).textContent).not.toContain('has arrived before');
    const page = await card({
      ...EMAIL,
      leftOut: 2,
      sameOrder: [other, { ...other, draftId: 'd2', cymbalId: 'c1' }],
    });
    expect(page.textContent).toContain('has arrived before');
    expect(page.textContent).toContain('2 attachments are not here');
    expect([...page.querySelectorAll('a')].map((link) => link.getAttribute('href'))).toEqual([
      '/register/d1',
      '/cymbals/c1',
    ]);
    expect(page.textContent).not.toContain('Update its delivery');
  });

  it('offers news about a delivery to a registered cymbal of that order', async () => {
    const page = await card(
      {
        ...EMAIL,
        sameOrder: [
          { draftId: 'd2', subject: 'Order', receivedAt: EMAIL.receivedAt, cymbalId: 'c1' },
        ],
      },
      [
        {
          id: 'p1',
          field: 'EXPECTED_BY',
          value: '2099-01-09',
          confidence: 'HIGH',
          mediaId: null,
          evidence: 'By',
        },
      ],
    );
    expect(page.textContent).toContain('Expected by: 2099-01-09.');
    [...page.querySelectorAll('button')]
      .find((button) => button.textContent.includes('Update its delivery'))!
      .click();
    const request = TestBed.inject(HttpTestingController).expectOne(
      '/api/ingestions/d9/delivery-news',
    );
    expect(request.request.body).toEqual({ cymbalId: 'c1' });
  });
});
