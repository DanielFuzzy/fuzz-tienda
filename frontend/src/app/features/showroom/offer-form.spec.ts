import { ClientOffer } from '../offers/offers.api';
import { statusOf } from './offer-form';

const offer = (more: Partial<ClientOffer> = {}): ClientOffer => ({
  id: 'o1',
  cymbalId: 'c1',
  cymbalName: 'Zildjian A Custom Crash 18"',
  asked: 3000,
  currency: 'MXN',
  amount: 2800,
  message: null,
  state: 'PENDING',
  counter: null,
  reply: null,
  agreed: null,
  createdAt: '2027-01-04T12:00:00Z',
  answeredAt: null,
  expiresAt: '2027-01-07T12:00:00Z',
  ...more,
});

describe('statusOf', () => {
  it('says what the client offered and until when the shop answers', () => {
    const status = statusOf(offer());
    expect(status).toContain('You offered');
    expect(status).toContain('2,800');
    expect(status).toContain('Jan 7, 2027');
  });

  it('names the price of the shop beside the offer', () => {
    const status = statusOf(offer({ state: 'COUNTERED', counter: 2900 }));
    expect(status).toContain('2,900');
    expect(status).toContain('2,800');
  });

  it('names the agreed price, and only the state once it is closed', () => {
    expect(statusOf(offer({ state: 'ACCEPTED', agreed: 2850 }))).toContain('2,850');
    expect(statusOf(offer({ state: 'DECLINED' }))).toBe('Declined');
  });
});
