import { Location } from '@angular/common';
import { Component, inject } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Router, RouterOutlet, provideRouter, withRouterConfig } from '@angular/router';
import { MessageBar, Messages } from './messages';
import { useLanguage } from './i18n/i18n';
import { QuestionDialog, Questions } from './questions';
import { Typed, Unsaved, unsavedGuard } from './unsaved';

@Component({ imports: [Typed], template: '<form cvTyped><input /></form>' })
class Form {}

@Component({ template: 'Other' })
class Other {}

@Component({
  imports: [MessageBar, QuestionDialog, RouterOutlet],
  template: '<router-outlet /><cv-questions /><cv-messages />',
})
class Root {
  readonly messages = inject(Messages);
}

describe('what is not saved', () => {
  let page: HTMLElement;
  let router: Router;
  let fixture: ComponentFixture<Root>;
  const settled = () => fixture.whenStable();

  beforeEach(async () => {
    await useLanguage('en');
    // The test browser has no dialogs.
    HTMLDialogElement.prototype.showModal ??= function (this: HTMLDialogElement) {
      this.open = true;
    };
    HTMLDialogElement.prototype.close ??= function (this: HTMLDialogElement) {
      this.open = false;
      this.dispatchEvent(new Event('close'));
    };
    TestBed.configureTestingModule({
      providers: [
        provideRouter(
          [
            { path: 'form', component: Form, canDeactivate: [unsavedGuard] },
            { path: 'other', component: Other },
          ],
          withRouterConfig({ canceledNavigationResolution: 'computed' }),
        ),
      ],
    });
    fixture = TestBed.createComponent(Root);
    page = fixture.nativeElement;
    router = TestBed.inject(Router);
    await router.navigateByUrl('/form');
    await settled();
  });

  const type = () =>
    page.querySelector('input')!.dispatchEvent(new Event('input', { bubbles: true }));
  const press = async (name: string) => {
    // It isn't stable while somebody is asked.
    await vi.waitFor(() => {
      fixture.detectChanges();
      [...page.querySelectorAll('button')]
        .find((each) => each.textContent.trim() === name)!
        .click();
    });
  };

  it('lets go of a form that nobody has touched', async () => {
    expect(await router.navigateByUrl('/other')).toBe(true);
    expect(TestBed.inject(Questions).asked()).toBeNull();
  });

  it('asks first, and stays or leaves as told', async () => {
    type();
    let left = router.navigateByUrl('/other');
    await press('Keep editing');
    expect(await left).toBe(false);
    expect(router.url).toBe('/form');
    await settled();
    expect(page.querySelector('dialog')!.open).toBe(false);

    left = router.navigateByUrl('/other');
    await press('Leave without saving');
    expect(await left).toBe(true);
    expect(TestBed.inject(Unsaved).any()).toBe(false);
  });

  it('does not ask once everything is saved, but again for what follows', async () => {
    type();
    TestBed.inject(Unsaved).settle();
    expect(await router.navigateByUrl('/other')).toBe(true);
    await router.navigateByUrl('/form');
    await settled();
    type();
    expect(TestBed.inject(Unsaved).any()).toBe(true);
  });

  it('holds back a closing tab only while something would be lost', () => {
    const close = () => {
      const event = new Event('beforeunload', { cancelable: true });
      dispatchEvent(event);
      return event.defaultPrevented;
    };
    TestBed.inject(Unsaved);
    expect(close()).toBe(false);
    type();
    expect(close()).toBe(true);
  });

  it('takes the escape key for a no', async () => {
    const answer = TestBed.inject(Questions).ask({ title: 'Sure?', yes: 'Delete', no: 'Keep it' });
    await settled();
    expect(page.querySelector('dialog')!.open).toBe(true);
    page.querySelector('dialog')!.close();
    expect(await answer).toBe(false);
  });

  it('says what was done, also on the next page', async () => {
    TestBed.inject(Messages).say('Saved.');
    await router.navigateByUrl('/other');
    await settled();
    expect(page.querySelector('cv-messages [role=status]')!.textContent.trim()).toBe('Saved.');
    expect(TestBed.inject(Location).path()).toBe('/other');
  });
});
