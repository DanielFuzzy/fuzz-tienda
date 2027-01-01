import { provideHttpClient, withInterceptors, withXhr } from '@angular/common/http';
import {
  ApplicationConfig,
  provideAppInitializer,
  provideBrowserGlobalErrorListeners,
} from '@angular/core';
import {
  TitleStrategy,
  provideRouter,
  withComponentInputBinding,
  withInMemoryScrolling,
  withRouterConfig,
} from '@angular/router';
import { routes } from './app.routes';
import { sessionExpiryInterceptor } from './core/auth/session-expiry.interceptor';
import { preferredLanguage, useLanguage } from './shared/i18n/i18n';
import { languageInterceptor } from './shared/i18n/language.interceptor';
import { PageTitles } from './shared/i18n/page-titles';

export const appConfig: ApplicationConfig = {
  providers: [
    provideBrowserGlobalErrorListeners(),
    provideAppInitializer(() => useLanguage(preferredLanguage())),
    { provide: TitleStrategy, useClass: PageTitles },
    provideRouter(
      routes,
      withComponentInputBinding(),
      // Whoever stays on a page after pressing back keeps the history as it was.
      withRouterConfig({ canceledNavigationResolution: 'computed' }),
      withInMemoryScrolling({ anchorScrolling: 'enabled', scrollPositionRestoration: 'enabled' }),
    ),
    // XHR, because fetch can't report the progress of an upload.
    provideHttpClient(withXhr(), withInterceptors([sessionExpiryInterceptor, languageInterceptor])),
  ],
};
