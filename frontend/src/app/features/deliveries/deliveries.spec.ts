import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { OpenDelivery, describeWait, isLate, today, trackingPage } from './deliveries.api';
import { DeliveryCard } from './delivery-card';

const wait = (expectedFrom: string | null, expectedBy: string | null) =>
  describeWait({ status: 'ORDERED', expectedFrom, expectedBy }, '2027-01-03');

describe('Deliveries', () => {
  it('counts the days from today', () => {
    expect(wait(null, null)).toBe('Nobody has said when it arrives');
    expect(wait(null, '2027-01-01')).toBe('2 days late');
    expect(wait(null, '2027-01-02')).toBe('1 day late');
    expect(wait('2027-01-01', '2027-01-03')).toBe('Expected today');
    expect(wait(null, '2027-01-04')).toBe('Expected tomorrow');
    expect(wait('2027-01-02', '2027-01-04')).toBe('Expected by tomorrow');
    expect(wait('2027-01-02', '2027-01-07')).toBe('Expected within 4 days');
    expect(wait('2027-01-06', '2027-01-10')).toBe('Expected in 3 to 7 days');
    // Across the change to summer time in many countries.
    const spring = { status: 'ORDERED' as const, expectedFrom: null, expectedBy: '2027-04-10' };
    expect(describeWait(spring, '2027-03-10')).toBe('Expected in 31 days');
    expect(isLate(spring, '2027-04-10')).toBe(false);
  });

  it('links only to carriers it knows', () => {
    expect(trackingPage({ carrier: 'UPS', trackingNumber: '1Z 9&' })).toBe(
      'https://www.ups.com/track?tracknum=1Z9%26',
    );
    expect(trackingPage({ carrier: 'Estafeta', trackingNumber: '1' })).toBeNull();
    expect(trackingPage({ carrier: 'UPS', trackingNumber: null })).toBeNull();
  });

  it('leads to the next steps once the owner says that it is here', async () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(DeliveryCard);
    const open: OpenDelivery = {
      acquisitionId: 'a1',
      cymbal: { id: 'c1', displayName: 'Paiste 2002' },
      delivery: {
        status: 'SHIPPED',
        expectedFrom: null,
        expectedBy: null,
        carrier: 'DHL',
        trackingNumber: 'JD01',
        arrivedOn: null,
      },
    };
    fixture.componentRef.setInput('open', open);
    await fixture.whenStable();
    const page: HTMLElement = fixture.nativeElement;
    expect(page.textContent).toContain('JD01');
    [...page.querySelectorAll('button')]
      .find((button) => button.textContent.trim() === 'It has arrived')!
      .click();
    const request = http.expectOne('/api/acquisitions/a1/delivery/arrival');
    expect(request.request.body).toEqual({ arrivedOn: today() });
    request.flush(null);
    await vi.waitFor(() => expect(navigate).toHaveBeenCalledWith(['/cymbals', 'c1', 'arrived']));
  });
});
