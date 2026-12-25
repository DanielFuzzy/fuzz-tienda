import { HttpInterceptorFn } from '@angular/common/http';
import { language } from './i18n';

/** The backend checks fields and has photos described in this language. */
export const languageInterceptor: HttpInterceptorFn = (request, next) =>
  next(
    request.url.startsWith('/api/')
      ? request.clone({ setHeaders: { 'Accept-Language': language() } })
      : request,
  );
