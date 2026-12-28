import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { CymbalPlace } from './cymbal-place';

const NOWHERE = { place: null, takenOut: null, movements: [] };
const inCase = (drawerNumber: number, compartment: number) => ({
  ...NOWHERE,
  place: { drawerNumber, compartment, frontToBack: 1, cymbalsInCompartment: 3, inFront: [] },
});

describe('CymbalPlace', () => {
  let http: HttpTestingController;
  let fixture: ComponentFixture<CymbalPlace>;

  const text = () => (fixture.nativeElement as HTMLElement).textContent;

  async function answer(drawers: object, location: object | null = null): Promise<void> {
    fixture.detectChanges();
    http.expectOne('/api/cymbals/c1/drawer').flush(drawers);
    http.expectOne('/api/cymbals/c1/storage').flush({ location, history: [] });
    await fixture.whenStable();
  }

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(CymbalPlace);
    fixture.componentRef.setInput('cymbalId', 'c1');
  });

  it('names the case, the column and the position, and follows a move', async () => {
    await answer(inCase(1, 4));
    expect(text()).toContain('Flight case 1 · Column C4');
    expect(text()).toContain('as number 2 from the front');

    fixture.componentInstance.reload();
    await answer(inCase(2, 7));
    expect(text()).toContain('Flight case 2 · Column C7');
    expect(text()).not.toContain('Flight case 1');
  });

  it('names a stack outside the flight cases', async () => {
    await answer(NOWHERE, { unitName: 'Blue bag', stackName: 'Front', position: 0, stackSize: 1 });
    expect(text()).toContain('Blue bag · Front');
  });

  it('says that a cymbal is out, and where it belongs', async () => {
    await answer({ ...NOWHERE, takenOut: { drawerNumber: 1, compartment: 4 } });
    expect(text()).toContain('Taken out for now');
    expect(text()).toContain('It belongs in flight case 1, column C4.');
  });

  it('says that a cymbal has no place', async () => {
    await answer(NOWHERE);
    expect(text()).toContain('No storage place');
  });
});
