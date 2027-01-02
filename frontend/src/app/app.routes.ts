import { Routes } from '@angular/router';
import { adminGuard, ownerGuard, signedInGuard } from './core/auth/signed-in.guard';
import { text } from './shared/i18n/i18n';
import { unsavedGuard } from './shared/unsaved';

/** Every page for admins asks before something typed is lost. */
function askingBeforeLoss(pages: Routes): Routes {
  return pages.map((page) =>
    page.redirectTo === undefined ? { ...page, canDeactivate: [unsavedGuard] } : page,
  );
}

export const routes: Routes = [
  {
    path: 'login',
    title: text('Sign in'),
    loadComponent: () => import('./features/auth/login-page').then((m) => m.LoginPage),
  },
  {
    path: 'registro',
    title: text('Create an account'),
    loadComponent: () => import('./features/auth/signup-page').then((m) => m.SignupPage),
  },
  {
    // In Google's settings of the sign-in, and in links. Never change this address.
    path: 'privacidad',
    title: text('Privacy notice'),
    loadComponent: () => import('./features/privacy/privacy-page').then((m) => m.PrivacyPage),
  },
  {
    // A person's own account, for clients and admins.
    path: 'cuenta',
    pathMatch: 'full',
    title: text('My account'),
    canActivate: [signedInGuard],
    loadComponent: () => import('./features/account/account-page').then((m) => m.AccountPage),
  },
  {
    // In the confirmation emails. Never change this address.
    path: 'cuenta/confirmar',
    title: text('My account'),
    loadComponent: () => import('./features/account/confirm-page').then((m) => m.ConfirmPage),
  },
  {
    path: 'cuenta/olvide-mi-contrasena',
    title: text('Forgot your password?'),
    loadComponent: () =>
      import('./features/account/forgot-password-page').then((m) => m.ForgotPasswordPage),
  },
  {
    // In the emails for a forgotten password. Never change this address.
    path: 'cuenta/nueva-contrasena',
    title: text('Choose a new password'),
    loadComponent: () =>
      import('./features/account/reset-password-page').then((m) => m.ResetPasswordPage),
  },
  {
    // The only pages for visitors. They read nothing but /api/showroom.
    // Links to it are in messages that visitors have sent. Never change this address again.
    path: 'catalogo',
    loadComponent: () => import('./features/showroom/showroom-frame').then((m) => m.ShowroomFrame),
    children: [
      {
        path: '',
        title: text('Our collection'),
        loadComponent: () => import('./features/showroom/landing-page').then((m) => m.LandingPage),
      },
      {
        path: 'platillos',
        title: text('Our collection'),
        loadComponent: () => import('./features/showroom/catalog-page').then((m) => m.CatalogPage),
      },
      {
        // A client's own lists. Visitors see why they have to sign in first.
        path: 'favoritos',
        title: text('My favorites'),
        loadComponent: () =>
          import('./features/showroom/favorites-page').then((m) => m.FavoritesPage),
      },
      {
        path: 'carrito',
        title: text('My cart'),
        loadComponent: () => import('./features/showroom/cart-page').then((m) => m.CartPage),
      },
      {
        path: 'pedidos',
        title: text('My orders'),
        canActivate: [signedInGuard],
        loadComponent: () =>
          import('./features/showroom/my-orders-page').then((m) => m.MyOrdersPage),
      },
      {
        // Stripe comes back here after a payment, and it is in the emails. Never change it.
        path: 'pedidos/:id',
        title: text('My orders'),
        canActivate: [signedInGuard],
        loadComponent: () => import('./features/showroom/my-order-page').then((m) => m.MyOrderPage),
      },
      {
        path: 'ofertas',
        title: text('My offers'),
        loadComponent: () =>
          import('./features/showroom/my-offers-page').then((m) => m.MyOffersPage),
      },
      {
        path: ':id',
        title: text('Our collection'),
        loadComponent: () => import('./features/showroom/exhibit-page').then((m) => m.ExhibitPage),
      },
    ],
  },
  // The shop, for everybody. Links to a drawer were once at the bare address too.
  {
    path: '',
    pathMatch: 'full',
    redirectTo: ({ queryParams }) => (queryParams['drawer'] ? 'storage' : 'catalogo'),
  },
  // The shop was here first, and links to it have been shared.
  { path: 'explore', pathMatch: 'full', redirectTo: 'catalogo' },
  { path: 'explore/catalog', redirectTo: 'catalogo/platillos' },
  { path: 'explore/:id', redirectTo: 'catalogo/:id' },
  {
    path: '',
    canActivate: [adminGuard],
    loadComponent: () => import('./core/layout/shell').then((m) => m.Shell),
    children: askingBeforeLoss([
      {
        path: 'offers',
        title: text('Offers'),
        loadComponent: () => import('./features/offers/offers-page').then((m) => m.OffersPage),
      },
      {
        path: 'emails',
        title: text('Emails'),
        loadComponent: () => import('./features/emails/emails-page').then((m) => m.EmailsPage),
      },
      {
        path: 'admins',
        title: text('Admins'),
        canActivate: [ownerGuard],
        loadComponent: () => import('./features/admins/admins-page').then((m) => m.AdminsPage),
      },
      {
        path: 'storage',
        pathMatch: 'full',
        title: text('Home'),
        loadComponent: () =>
          import('./features/storage/drawers/drawers-page').then((m) => m.DrawersPage),
      },
      {
        path: 'dashboard',
        title: text('Dashboard'),
        loadComponent: () =>
          import('./features/dashboard/dashboard-page').then((m) => m.DashboardPage),
      },
      {
        path: 'collection',
        title: text('Collection'),
        loadComponent: () =>
          import('./features/collection/collection-page').then((m) => m.CollectionPage),
      },
      {
        path: 'scan',
        title: text('Scan cymbals'),
        loadComponent: () => import('./features/scan/scan-page').then((m) => m.ScanPage),
      },
      {
        path: 'scan/:id',
        title: text('Scan cymbals'),
        loadComponent: () => import('./features/scan/scan-batch-page').then((m) => m.ScanBatchPage),
      },
      {
        path: 'scan/:batch/form/:draft',
        title: text('Register a cymbal'),
        loadComponent: () => import('./features/scan/sheet-page').then((m) => m.SheetPage),
      },
      {
        // Only for drafts that a forwarded email has started.
        path: 'register/:draft',
        title: text('Register a cymbal'),
        loadComponent: () =>
          import('./features/collection/cymbal-form-page').then((m) => m.CymbalFormPage),
      },
      { path: 'register', redirectTo: 'scan' },
      { path: 'bulk', redirectTo: 'scan' },
      { path: 'bulk/:id', redirectTo: 'scan/:id' },
      {
        path: 'cymbals/:id',
        title: text('Cymbal'),
        loadComponent: () => import('./features/collection/cymbal-page').then((m) => m.CymbalPage),
      },
      {
        path: 'cymbals/:id/arrived',
        title: text('It has arrived'),
        loadComponent: () =>
          import('./features/deliveries/arrival-page').then((m) => m.ArrivalPage),
      },
      {
        path: 'deliveries',
        title: text('On their way'),
        loadComponent: () =>
          import('./features/deliveries/deliveries-page').then((m) => m.DeliveriesPage),
      },
      {
        path: 'imports/new',
        title: text('Follow a purchase'),
        loadComponent: () =>
          import('./features/imports/new-import-page').then((m) => m.NewImportPage),
      },
      {
        path: 'imports/:id',
        title: text('Purchase on its way'),
        loadComponent: () => import('./features/imports/import-page').then((m) => m.ImportPage),
      },
      {
        path: 'cymbals/:id/edit',
        title: text('Edit cymbal'),
        loadComponent: () =>
          import('./features/collection/cymbal-form-page').then((m) => m.CymbalFormPage),
      },
      {
        path: 'catalog',
        title: text('Models and brands'),
        loadComponent: () => import('./features/catalog/catalog-page').then((m) => m.CatalogPage),
      },
      {
        path: 'storage/place/:id',
        title: text('Find a place'),
        loadComponent: () =>
          import('./features/storage/drawers/place-page').then((m) => m.PlacePage),
      },
      {
        path: 'storage/plans/:id',
        title: text('Put them away'),
        loadComponent: () =>
          import('./features/storage/plans/checklist-page').then((m) => m.ChecklistPage),
      },
      {
        path: 'storage/other',
        title: text('Other storage'),
        loadComponent: () => import('./features/storage/storage-page').then((m) => m.StoragePage),
      },
      {
        path: 'movements',
        title: text('Movements'),
        loadComponent: () =>
          import('./features/storage/drawers/movements-page').then((m) => m.MovementsPage),
      },
      {
        path: 'studio',
        title: text('Backgrounds and logo'),
        loadComponent: () =>
          import('./features/studio/backgrounds-page').then((m) => m.BackgroundsPage),
      },
      {
        path: 'sounds',
        title: text('Sound library'),
        loadComponent: () => import('./features/sounds/sounds-page').then((m) => m.SoundsPage),
      },
      {
        path: 'sounds/setup',
        title: text('What to record'),
        loadComponent: () =>
          import('./features/sounds/categories-page').then((m) => m.CategoriesPage),
      },
      {
        path: 'orders',
        title: text('Orders'),
        loadComponent: () => import('./features/orders/orders-page').then((m) => m.OrdersPage),
      },
      {
        // In the email about a new order. Never change this address.
        path: 'orders/:id',
        title: text('Orders'),
        loadComponent: () => import('./features/orders/order-page').then((m) => m.OrderPage),
      },
      {
        path: 'sales',
        title: text('Sales'),
        loadComponent: () => import('./features/sales/sales-page').then((m) => m.SalesPage),
      },
      {
        path: 'sales/setup',
        title: text('Setup for ZapLister'),
        loadComponent: () => import('./features/sales/setup-page').then((m) => m.SetupPage),
      },
      {
        path: 'sales/markets',
        title: text('Costs and targets'),
        loadComponent: () => import('./features/pricing/markets-page').then((m) => m.MarketsPage),
      },
      {
        path: 'sales/past',
        title: text('Past sales'),
        loadComponent: () =>
          import('./features/pricing/past-sales-page').then((m) => m.PastSalesPage),
      },
      {
        path: 'sales/:id',
        title: text('Listing'),
        loadComponent: () => import('./features/sales/listing-page').then((m) => m.ListingPage),
      },
      {
        path: 'scout',
        title: text('Gear Scout'),
        loadComponent: () => import('./features/scout/scout-page').then((m) => m.ScoutPage),
      },
      {
        path: 'scout/quote',
        title: text('Work out a delivered cost'),
        loadComponent: () => import('./features/scout/quote-page').then((m) => m.QuotePage),
      },
      {
        path: 'scout/finds/:id',
        title: text('Find'),
        loadComponent: () => import('./features/scout/find-page').then((m) => m.FindPage),
      },
      {
        path: 'gifts',
        title: text('Gifts'),
        loadComponent: () => import('./features/gifts/gifts-page').then((m) => m.GiftsPage),
      },
      {
        path: 'acquisitions',
        title: text('Acquisitions'),
        loadComponent: () =>
          import('./features/acquisitions/acquisitions-page').then((m) => m.AcquisitionsPage),
      },
      {
        path: 'valuation',
        title: text('Valuation'),
        loadComponent: () =>
          import('./features/valuation/valuation-page').then((m) => m.ValuationPage),
      },
      {
        path: 'qr',
        title: text('QR labels'),
        loadComponent: () => import('./features/qr/qr-page').then((m) => m.QrPage),
      },
      {
        path: 'qr/print',
        title: text('Print labels'),
        loadComponent: () => import('./features/qr/print-page').then((m) => m.PrintPage),
      },
      {
        // Printed on every generated label. Never change this address.
        path: 'q/:code',
        title: text('QR label'),
        loadComponent: () => import('./features/qr/code-page').then((m) => m.CodePage),
      },
      {
        path: '**',
        title: text('Page not found'),
        loadComponent: () => import('./core/layout/not-found').then((m) => m.NotFound),
      },
    ]),
  },
];
