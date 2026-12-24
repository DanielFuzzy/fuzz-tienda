import { Routes } from '@angular/router';
import { signedInGuard } from './core/auth/signed-in.guard';

export const routes: Routes = [
  {
    path: 'login',
    title: 'Sign in · Cymbal Vault',
    loadComponent: () => import('./features/auth/login-page').then((m) => m.LoginPage),
  },
  {
    path: '',
    canActivate: [signedInGuard],
    loadComponent: () => import('./core/layout/shell').then((m) => m.Shell),
    children: [
      {
        path: '',
        pathMatch: 'full',
        title: 'Dashboard · Cymbal Vault',
        loadComponent: () =>
          import('./features/dashboard/dashboard-page').then((m) => m.DashboardPage),
      },
      {
        path: 'collection',
        title: 'Collection · Cymbal Vault',
        loadComponent: () =>
          import('./features/collection/collection-page').then((m) => m.CollectionPage),
      },
      {
        path: 'register',
        title: 'Register a cymbal · Cymbal Vault',
        loadComponent: () =>
          import('./features/collection/cymbal-form-page').then((m) => m.CymbalFormPage),
      },
      {
        path: 'register/:draft',
        title: 'Register a cymbal · Cymbal Vault',
        loadComponent: () =>
          import('./features/collection/cymbal-form-page').then((m) => m.CymbalFormPage),
      },
      {
        path: 'cymbals/:id',
        title: 'Cymbal · Cymbal Vault',
        loadComponent: () => import('./features/collection/cymbal-page').then((m) => m.CymbalPage),
      },
      {
        path: 'cymbals/:id/edit',
        title: 'Edit cymbal · Cymbal Vault',
        loadComponent: () =>
          import('./features/collection/cymbal-form-page').then((m) => m.CymbalFormPage),
      },
      {
        path: 'catalog',
        title: 'Catalog · Cymbal Vault',
        loadComponent: () => import('./features/catalog/catalog-page').then((m) => m.CatalogPage),
      },
      {
        path: 'storage',
        title: 'Storage · Cymbal Vault',
        loadComponent: () => import('./features/storage/storage-page').then((m) => m.StoragePage),
      },
      {
        path: 'acquisitions',
        title: 'Acquisitions · Cymbal Vault',
        loadComponent: () =>
          import('./features/acquisitions/acquisitions-page').then((m) => m.AcquisitionsPage),
      },
      {
        path: 'valuation',
        title: 'Valuation · Cymbal Vault',
        loadComponent: () =>
          import('./features/valuation/valuation-page').then((m) => m.ValuationPage),
      },
      {
        path: 'qr',
        title: 'QR labels · Cymbal Vault',
        loadComponent: () => import('./features/qr/qr-page').then((m) => m.QrPage),
      },
      {
        path: 'qr/print',
        title: 'Print labels · Cymbal Vault',
        loadComponent: () => import('./features/qr/print-page').then((m) => m.PrintPage),
      },
      {
        // Printed on every generated label. Never change this address.
        path: 'q/:code',
        title: 'QR label · Cymbal Vault',
        loadComponent: () => import('./features/qr/code-page').then((m) => m.CodePage),
      },
      {
        path: '**',
        title: 'Page not found · Cymbal Vault',
        loadComponent: () => import('./core/layout/not-found').then((m) => m.NotFound),
      },
    ],
  },
];
