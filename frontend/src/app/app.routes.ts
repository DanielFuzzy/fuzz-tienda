import { Routes } from '@angular/router';
import { signedInGuard } from './core/auth/signed-in.guard';
import { text } from './shared/i18n/i18n';

export const routes: Routes = [
  {
    path: 'login',
    title: text('Sign in'),
    loadComponent: () => import('./features/auth/login-page').then((m) => m.LoginPage),
  },
  {
    // The only pages for visitors. They read nothing but /api/showroom.
    path: 'explore',
    loadComponent: () => import('./features/showroom/showroom-frame').then((m) => m.ShowroomFrame),
    children: [
      {
        path: '',
        title: text('Our collection'),
        loadComponent: () =>
          import('./features/showroom/showroom-page').then((m) => m.ShowroomPage),
      },
      {
        path: ':id',
        title: text('Our collection'),
        loadComponent: () => import('./features/showroom/exhibit-page').then((m) => m.ExhibitPage),
      },
    ],
  },
  {
    path: '',
    canActivate: [signedInGuard],
    loadComponent: () => import('./core/layout/shell').then((m) => m.Shell),
    children: [
      {
        path: '',
        pathMatch: 'full',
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
        path: 'register',
        title: text('Register a cymbal'),
        loadComponent: () =>
          import('./features/collection/cymbal-form-page').then((m) => m.CymbalFormPage),
      },
      {
        path: 'register/:draft',
        title: text('Register a cymbal'),
        loadComponent: () =>
          import('./features/collection/cymbal-form-page').then((m) => m.CymbalFormPage),
      },
      {
        path: 'bulk',
        title: text('Register several cymbals'),
        loadComponent: () => import('./features/batch/batches-page').then((m) => m.BatchesPage),
      },
      {
        path: 'bulk/:id',
        title: text('Register several cymbals'),
        loadComponent: () => import('./features/batch/batch-page').then((m) => m.BatchPage),
      },
      {
        path: 'bulk/:batch/sheet/:draft',
        title: text('Check each cymbal'),
        loadComponent: () => import('./features/batch/sheet-page').then((m) => m.SheetPage),
      },
      {
        path: 'bulk/:id/review',
        title: text('Review and register'),
        loadComponent: () => import('./features/batch/review-page').then((m) => m.ReviewPage),
      },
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
        path: 'cymbals/:id/edit',
        title: text('Edit cymbal'),
        loadComponent: () =>
          import('./features/collection/cymbal-form-page').then((m) => m.CymbalFormPage),
      },
      {
        path: 'catalog',
        title: text('Catalog'),
        loadComponent: () => import('./features/catalog/catalog-page').then((m) => m.CatalogPage),
      },
      {
        path: 'storage',
        title: text('Storage'),
        loadComponent: () =>
          import('./features/storage/drawers/drawers-page').then((m) => m.DrawersPage),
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
        title: text('Background and logo'),
        loadComponent: () => import('./features/studio/look-page').then((m) => m.LookPage),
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
        path: 'sales/:id',
        title: text('Listing'),
        loadComponent: () => import('./features/sales/listing-page').then((m) => m.ListingPage),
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
    ],
  },
];
