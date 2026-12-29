import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { AuthService } from './auth.service';

export const signedInGuard: CanActivateFn = async (_route, state) => {
  const auth = inject(AuthService);
  const router = inject(Router);
  // An unreachable server also leads to the sign-in page, which reports the problem on submit.
  const signedIn = await auth.isSignedIn().catch(() => false);
  if (!signedIn && state.url === '/') {
    // Who only knows the address of the shop wants to see the shop.
    return router.createUrlTree(['/catalogo']);
  }
  return signedIn || router.createUrlTree(['/login'], { queryParams: { returnTo: state.url } });
};
