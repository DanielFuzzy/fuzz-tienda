import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MediaItem, PhotoOrientation } from './media.api';
import { PhotoOrientationControl } from './photo-orientation';

describe('PhotoOrientationControl', () => {
  let http: HttpTestingController;
  let fixture: ComponentFixture<PhotoOrientationControl>;
  let page: HTMLElement;
  let changes: number;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(PhotoOrientationControl);
    page = fixture.nativeElement;
    changes = 0;
    fixture.componentInstance.changed.subscribe(() => changes++);
  });

  function show(
    orientation: PhotoOrientation | null,
    status: MediaItem['status'] = 'READY',
  ): Promise<unknown> {
    fixture.componentRef.setInput('photo', {
      id: 'm1',
      fileName: 'back.jpg',
      version: 4,
      status,
      orientation,
    } as MediaItem);
    return fixture.whenStable();
  }

  const buttons = () =>
    Array.from(page.querySelectorAll('button')).map((each) => each.textContent!.trim());

  function click(name: string): void {
    Array.from(page.querySelectorAll('button'))
      .find((each) => each.textContent!.trim() === name)!
      .click();
  }

  it('asks when it is not certain, and takes either answer', async () => {
    await show({ status: 'UNCERTAIN', turned: false });
    expect(page.textContent).toContain('Is this photo the right way up?');
    click('Yes, leave it');
    const kept = http.expectOne({ method: 'PUT', url: '/api/media/m1/orientation' });
    expect(kept.request.body).toEqual({ version: 4, turned: false });
    kept.flush(null);
    await vi.waitFor(() => expect(changes).toBe(1));
    await fixture.whenStable();
    click('Turn it 180°');
    const turned = http.expectOne('/api/media/m1/orientation');
    expect(turned.request.body).toEqual({ version: 4, turned: true });
    turned.flush({ detail: 'Reload it' }, { status: 409, statusText: 'Conflict' });
    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(page.querySelector('[role=alert]')?.textContent).toContain('Reload it');
    });
  });

  it('says what was turned and offers to undo it', async () => {
    await show({ status: 'AUTOMATIC', turned: true });
    expect(page.textContent).toContain('automatically');
    expect(page.textContent).toContain('The original is unchanged');
    expect(buttons()).toEqual(['Turn it back']);
    await show({ status: 'CONFIRMED', turned: true });
    expect(page.textContent).toContain('Turned by you');
    click('Turn it back');
    expect(http.expectOne('/api/media/m1/orientation').request.body.turned).toBe(false);
  });

  it('stays quiet about photos that are fine', async () => {
    await show({ status: 'AUTOMATIC', turned: false });
    expect(page.textContent!.trim()).toBe('Turn it 180°');
    await show({ status: 'CONFIRMED', turned: true }, 'PROCESSING');
    expect(buttons()).toEqual([]);
    await show(null);
    expect(page.textContent!.trim()).toBe('');
  });
});
