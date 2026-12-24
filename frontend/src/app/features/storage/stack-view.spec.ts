import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { StackView } from './stack-view';

describe('StackView', () => {
  it('shows the top cymbal first and moves up towards it', async () => {
    TestBed.configureTestingModule({ providers: [provideRouter([])] });
    const fixture = TestBed.createComponent(StackView);
    fixture.componentRef.setInput('stack', {
      cymbals: [
        { id: 'a', displayName: 'Ride 24″', diameterInches: 24 },
        { id: 'b', displayName: 'Splash 12″', diameterInches: 12 },
      ],
      maxDiameterInches: null,
    });
    const moved = vi.fn();
    fixture.componentInstance.moved.subscribe(moved);
    await fixture.whenStable();
    const page: HTMLElement = fixture.nativeElement;

    expect([...page.querySelectorAll('a')].map((a) => a.textContent)).toEqual([
      'Splash 12″',
      'Ride 24″',
    ]);
    expect(page.querySelector<HTMLElement>('.profile')!.style.width).toBe('50%');
    expect(
      page.querySelector<HTMLButtonElement>('[aria-label="Move Splash 12″ up"]')!.disabled,
    ).toBe(true);
    page.querySelector<HTMLButtonElement>('[aria-label="Move Ride 24″ up"]')!.click();
    expect(moved.mock.calls[0][0]).toMatchObject({ cymbal: { id: 'a' }, position: 1 });
  });
});
