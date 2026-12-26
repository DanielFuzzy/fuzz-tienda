import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { CymbalStorage } from './cymbal-storage';
import { describePosition } from './storage.api';

const SUGGESTION = {
  unitName: 'Case',
  stackId: 's1',
  stackName: 'Main',
  position: 1,
  othersInStack: 2,
  unitVersion: 7,
  reasons: ['Lift 1 cymbal first.'],
};
const ADVICE = '/api/cymbals/c1/storage/recommendation';

describe('CymbalStorage', () => {
  let http: HttpTestingController;
  let fixture: ComponentFixture<CymbalStorage>;
  let page: HTMLElement;

  beforeEach(async () => {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(CymbalStorage);
    fixture.componentRef.setInput('cymbalId', 'c1');
    page = fixture.nativeElement;
    fixture.detectChanges();
    http.expectOne('/api/cymbals/c1/storage').flush({ location: null, history: [] });
    await fixture.whenStable();
    click('Find a place');
    fixture.detectChanges();
    http.expectOne(ADVICE).flush({ suggestions: [SUGGESTION], rejections: [] });
    await fixture.whenStable();
  });

  function click(label: string): void {
    [...page.querySelectorAll('button')].find((b) => b.textContent.trim() === label)!.click();
  }

  it('records a move only after the owner confirms it', async () => {
    expect(page.textContent).toContain('Recommended');
    click('Choose');
    await fixture.whenStable();
    http.expectNone('/api/cymbals/c1/storage/moves');
    expect(page.textContent).toContain('as number 2 from the bottom');

    click("It's there now");
    expect(http.expectOne('/api/cymbals/c1/storage/moves').request.body).toEqual({
      stackId: 's1',
      position: 1,
      unitVersion: 7,
    });
  });

  it('asks for new advice when the stack has changed meanwhile', async () => {
    click('Choose');
    await fixture.whenStable();
    click("It's there now");
    http
      .expectOne('/api/cymbals/c1/storage/moves')
      .flush({ detail: 'It changed' }, { status: 409, statusText: 'Conflict' });
    const renewed = await vi.waitFor(() => {
      fixture.detectChanges();
      return http.expectOne(ADVICE);
    });
    renewed.flush({ suggestions: [], rejections: [] });
    await fixture.whenStable();

    expect(page.querySelector('[role=alert]')?.textContent).toContain('It changed');
    expect(page.textContent).toContain('No stack can take this cymbal.');
    expect(page.textContent).not.toContain("It's there now");
  });
});

describe('CymbalStorage of an archived cymbal', () => {
  it('asks again, because archiving frees the place', async () => {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(CymbalStorage);
    fixture.componentRef.setInput('cymbalId', 'c1');
    fixture.detectChanges();
    http.expectOne('/api/cymbals/c1/storage').flush({ location: null, history: [] });
    await fixture.whenStable();

    fixture.componentRef.setInput('readOnly', true);
    fixture.detectChanges();
    http.expectOne('/api/cymbals/c1/storage');
  });
});

describe('CymbalStorage without any stacks', () => {
  it('shows only what is not told by the drawers', async () => {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    const stay = { stackName: 'C3', placedAt: '2026-01-01T00:00:00Z', endedAt: null };
    const answer = async (id: string, history: object[]) => {
      const fixture = TestBed.createComponent(CymbalStorage);
      fixture.componentRef.setInput('cymbalId', id);
      fixture.componentRef.setInput('offered', false);
      fixture.detectChanges();
      TestBed.inject(HttpTestingController)
        .expectOne(`/api/cymbals/${id}/storage`)
        .flush({ location: null, history });
      await fixture.whenStable();
      return (fixture.nativeElement as HTMLElement).textContent;
    };
    expect(await answer('c1', [{ ...stay, unitName: 'Drawer 1', inDrawer: true }])).toBe('');
    expect(await answer('c2', [{ ...stay, unitName: 'Old bag', inDrawer: false }])).toContain(
      'Old bag',
    );
  });
});

describe('describePosition', () => {
  it('names the ends of the stack', () => {
    expect(describePosition(0, 0)).toBe('as the only cymbal');
    expect(describePosition(0, 3)).toBe('at the bottom');
    expect(describePosition(2, 3)).toBe('as number 3 from the bottom');
    expect(describePosition(3, 3)).toBe('on top');
  });
});
