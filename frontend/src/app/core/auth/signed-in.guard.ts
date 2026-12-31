import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { AuthService } from './auth.service';

/** Any account: a client's own page. */
export const signedInGuard: CanActivateFn = async (_route, state) => {
  const auth = inject(AuthService);
  const router = inject(Router);
  // An unreachable server also leads to the sign-in page, which reports the problem on submit.
  const signedIn = await auth.isSignedIn().catch(() => false);
  return signedIn || router.createUrlTree(['/login'], { queryParams: { returnTo: state.url } });
};

/** The private area. A client who opens it goes back to the shop. */
export const adminGuard: CanActivateFn = async (_route, state) => {
  const auth = inject(AuthService);
  const router = inject(Router);
  const session = await auth.current().catch(() => null);
  if (!session?.authenticated) {
    return router.createUrlTree(['/login'], { queryParams: { returnTo: state.url } });
  }
  return session.role === 'admin' || router.createUrlTree(['/catalogo']);
};

/** Only the owner manages the admins. */
export const ownerGuard: CanActivateFn = async () => {
  const auth = inject(AuthService);
  const router = inject(Router);
  return (await auth.isOwner().catch(() => false)) || router.createUrlTree(['/storage']);
};
