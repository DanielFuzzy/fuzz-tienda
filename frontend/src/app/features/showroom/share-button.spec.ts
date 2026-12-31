import { ComponentFixture, TestBed } from '@angular/core/testing';
import { useLanguage } from '../../shared/i18n/i18n';
import { ShareButton } from './share-button';
import { Exhibit } from './showroom.api';

const CRASH: Exhibit = {
  id: 'a1',
  manufacturer: 'Zildjian',
  productLine: 'K',
  model: 'Dark Crash',
  type: 'CRASH',
  diameterInches: 18,
  grade: 'GOOD',
  availability: 'AVAILABLE_FOR_PURCHASE',
  price: null,
  recency: 1,
  cutOut: false,
  photo: null,
};
const ADDRESS = `${location.origin}/catalogo/a1`;

describe('ShareButton', () => {
  const before = {
    share: Object.getOwnPropertyDescriptor(navigator, 'share'),
    clipboard: Object.getOwnPropertyDescriptor(navigator, 'clipboard'),
  };
  let fixture: ComponentFixture<ShareButton>;
  let page: HTMLElement;

  function device(name: 'share' | 'clipboard', value: unknown): void {
    Object.defineProperty(navigator, name, { configurable: true, value });
  }

  beforeEach(async () => {
    await useLanguage('en');
    device('share', undefined);
    device('clipboard', undefined);
    fixture = TestBed.createComponent(ShareButton);
    fixture.componentRef.setInput('exhibit', CRASH);
    page = fixture.nativeElement;
    await fixture.whenStable();
  });

  afterEach(async () => {
    for (const name of ['share', 'clipboard'] as const) {
      const original = before[name];
      if (original) {
        Object.defineProperty(navigator, name, original);
      } else {
        Reflect.deleteProperty(navigator, name);
      }
    }
    await useLanguage('en');
  });

  const press = () => page.querySelector('button')!.click();
  const status = () => page.querySelector('[role=status]')!.textContent!.trim();
  const failing = (name: string) => vi.fn().mockRejectedValue(new DOMException('no', name));
  async function settled(): Promise<void> {
    await new Promise((resolve) => setTimeout(resolve));
    await fixture.whenStable();
  }

  it('hands the plain address to the device during the press itself', async () => {
    const share = vi.fn().mockResolvedValue(undefined);
    const writeText = vi.fn();
    device('share', share);
    device('clipboard', { writeText });
    press();
    // Before anything was waited for, or browsers would refuse it.
    expect(share).toHaveBeenCalledExactlyOnceWith({
      title: 'Zildjian K Dark Crash',
      text: 'Zildjian K Dark Crash · Crash · 18″',
      url: ADDRESS,
    });
    await settled();
    expect(writeText).not.toHaveBeenCalled();
    expect(status()).toBe('');
  });

  it('copies the address where the device can not share, in both languages', async () => {
    const writeText = vi.fn().mockResolvedValue(undefined);
    device('clipboard', { writeText });
    press();
    await settled();
    expect(writeText).toHaveBeenCalledExactlyOnceWith(ADDRESS);
    expect(status()).toBe('Link copied.');
    await useLanguage('es');
    await fixture.whenStable();
    expect(status()).toBe('Enlace copiado.');
    expect(page.querySelector('button')!.textContent!.trim()).toBe('Compartir');
  });

  it('stays silent when the visitor changes their mind', async () => {
    const writeText = vi.fn();
    device('share', failing('AbortError'));
    device('clipboard', { writeText });
    press();
    await settled();
    expect(writeText).not.toHaveBeenCalled();
    expect(status()).toBe('');
  });

  it('copies the address when sharing fails', async () => {
    const writeText = vi.fn().mockResolvedValue(undefined);
    device('share', failing('NotAllowedError'));
    device('clipboard', { writeText });
    press();
    await settled();
    expect(writeText).toHaveBeenCalledExactlyOnceWith(ADDRESS);
    expect(status()).toBe('Link copied.');
  });

  it('asks the device only once at a time', async () => {
    const share = vi.fn().mockReturnValue(new Promise(() => undefined));
    device('share', share);
    press();
    press();
    expect(share).toHaveBeenCalledOnce();
  });

  it.each([
    ['is missing', undefined],
    ['refuses', { writeText: failing('NotAllowedError') }],
  ])('shows the address to be copied by hand when the clipboard %s', async (_, clipboard) => {
    device('clipboard', clipboard);
    press();
    await settled();
    expect(status()).toBe('Copy this link');
    const field = page.querySelector<HTMLInputElement>('label input')!;
    expect(field.value).toBe(ADDRESS);
    expect(field.readOnly).toBe(true);
    field.dispatchEvent(new Event('focus'));
    expect([field.selectionStart, field.selectionEnd]).toEqual([0, ADDRESS.length]);
  });

  it('forgets the cymbal before, also when its copy arrives late', async () => {
    let arrive: () => void = () => undefined;
    const writeText = vi.fn(() => new Promise<void>((resolve) => (arrive = resolve)));
    device('clipboard', { writeText });
    press();
    fixture.componentRef.setInput('exhibit', { ...CRASH, id: 'b2', model: 'Ride' });
    await fixture.whenStable();
    arrive();
    await settled();
    expect(status()).toBe('');

    const share = vi.fn().mockResolvedValue(undefined);
    device('share', share);
    press();
    expect(share.mock.lastCall![0]).toMatchObject({
      title: 'Zildjian K Ride',
      url: `${location.origin}/catalogo/b2`,
    });
  });
});
