import { httpResource } from '@angular/common/http';
import {
  Component,
  DestroyRef,
  ElementRef,
  computed,
  effect,
  inject,
  linkedSignal,
  signal,
  untracked,
  viewChild,
} from '@angular/core';
import {
  IsActiveMatchOptions,
  NavigationEnd,
  Router,
  RouterLink,
  RouterLinkActive,
  RouterOutlet,
} from '@angular/router';
import { toSignal } from '@angular/core/rxjs-interop';
import { filter, map } from 'rxjs';
import { describeError } from '../api/problem';
import { AuthService } from '../auth/auth.service';
import { Todo } from '../../features/todo/todo';
import { DeliveriesApi, OpenDelivery } from '../../features/deliveries/deliveries.api';
import { BrandLogo } from '../../shared/brand-logo';
import { CurrencySwitch } from '../../shared/currency-switch';
import { ReportingCurrency, reloadWithCurrency } from '../../shared/reporting-currency';
import { Unsaved } from '../../shared/unsaved';
import { TranslatePipe, text } from '../../shared/i18n/i18n';

@Component({
  selector: 'cv-shell',
  imports: [BrandLogo, CurrencySwitch, TranslatePipe, RouterLink, RouterLinkActive, RouterOutlet],
  templateUrl: './shell.html',
  styleUrl: './shell.scss',
  host: {
    '(document:keydown.escape)': 'menuOpen.set(false)',
    '(document:click)': 'closeOutside($event)',
    '(document:visibilitychange)': 'lookAgain()',
  },
})
export class Shell {
  private readonly router = inject(Router);
  private readonly unsaved = inject(Unsaved);
  private readonly todo = inject(Todo);
  protected readonly auth = inject(AuthService);
  protected readonly error = signal<string | null>(null);

  private readonly reporting = inject(ReportingCurrency);
  private readonly currencies = httpResource<{ reporting: string | null }>(() => '/api/currencies');
  protected readonly currency = computed(() =>
    this.currencies.hasValue() ? this.currencies.value().reporting : null,
  );

  /** Looking into the cases, scanning and finding a cymbal is nearly all that happens here. */
  protected readonly links = [
    { path: '/storage', label: text('Home'), icon: 'M4 11l8-7 8 7v9h-5v-6H9v6H4z' },
    {
      path: '/collection',
      label: text('Collection'),
      icon: 'M12 3a9 9 0 1 0 0 18a9 9 0 1 0 0-18M12 9a3 3 0 1 0 0 6a3 3 0 1 0 0-6',
    },
    {
      path: '/deliveries',
      label: text('On their way'),
      icon: 'M3 7h11v9H3zM14 10h4l3 3v3h-7zM7 16a2 2 0 1 0 0 4a2 2 0 1 0 0-4M17 16a2 2 0 1 0 0 4a2 2 0 1 0 0-4',
    },
  ];
  /** Without what is only chosen on a page. */
  private readonly page = toSignal(
    this.router.events.pipe(
      filter((event) => event instanceof NavigationEnd),
      map((event) => event.urlAfterRedirects.split('?')[0]),
    ),
  );
  private readonly deliveryChanges = inject(DeliveriesApi).changes;
  /** Asked for again on every page, because a purchase can also arrive by email. */
  private readonly deliveries = httpResource<OpenDelivery[]>(() => {
    this.page();
    this.deliveryChanges();
    return '/api/deliveries';
  });
  private readonly onTheirWay = linkedSignal<number | undefined, number>({
    source: () => (this.deliveries.hasValue() ? this.deliveries.value().length : undefined),
    computation: (now, before) => now ?? before?.value ?? 0,
  });
  protected readonly counts = computed<Record<string, number>>(() => ({
    '/deliveries': this.onTheirWay() + this.todo.imports(),
    '/orders': this.todo.toShip() + this.todo.toLookAt(),
    '/offers': this.todo.toAnswer(),
  }));
  /** What waits behind the three dots, so that nobody has to look there first. */
  protected readonly hidden = computed(() =>
    this.groups()
      .flatMap((group) => group.links)
      .reduce((sum, link) => sum + (this.counts()[link.path] ?? 0), 0),
  );
  /** The home page is only itself, also with a column chosen. */
  protected readonly match = (path: string): IsActiveMatchOptions => ({
    paths: path === '/storage' ? 'exact' : 'subset',
    queryParams: 'ignored',
    matrixParams: 'ignored',
    fragment: 'ignored',
  });
  /** In the side bar on a wide screen. On a phone they wait behind the three dots. */
  protected readonly groups = computed(() =>
    [
      {
        title: null,
        links: [
          {
            path: '/scan',
            label: text('Scan cymbals'),
            icon: 'M4 8V4h4M16 4h4v4M20 16v4h-4M8 20H4v-4M4 12h16',
          },
          {
            path: '/dashboard',
            label: text('Dashboard'),
            icon: 'M4 4h7v9H4zM13 4h7v5h-7zM13 11h7v9h-7zM4 15h7v5H4z',
          },
        ],
      },
      {
        title: text('Selling'),
        links: [
          {
            path: '/orders',
            label: text('Orders'),
            icon: 'M6 3h12v18l-3-2-3 2-3-2-3 2zM9 8h6M9 12h6',
          },
          { path: '/offers', label: text('Offers'), icon: 'M4 6h11l5 6-5 6H4zM8 12h5' },
          { path: '/sales', label: text('Sales'), icon: 'M4 4h8l8 8-8 8-8-8zM8.5 8.5v.01' },
          {
            path: '/gifts',
            label: text('Gifts'),
            icon: 'M4 9h16v4H4zM6 13h12v7H6zM12 9v11M12 9C8 9 6 4 9 4s3 5 3 5 0-5 3-5 1 5-3 5',
          },
          {
            path: '/catalogo',
            label: text('See the shop'),
            icon: 'M2 12s4-7 10-7 10 7 10 7-4 7-10 7-10-7-10-7M12 9a3 3 0 1 0 0 6a3 3 0 1 0 0-6',
          },
        ],
      },
      {
        title: text('Money'),
        links: [
          {
            path: '/acquisitions',
            label: text('Acquisitions'),
            icon: 'M6 8h12l1 12H5zM9 8a3 3 0 0 1 6 0',
          },
          {
            path: '/valuation',
            label: text('Valuation'),
            icon: 'M4 20V10M10 20V4M16 20v-8M21 20H3',
          },
        ],
      },
      {
        title: text('Workshop'),
        links: [
          {
            path: '/qr',
            label: text('QR labels'),
            icon: 'M4 4h6v6H4zM14 4h6v6h-6zM4 14h6v6H4zM14 14h3v3h-3zM18 18h2v2h-2z',
          },
          {
            path: '/sounds',
            label: text('Sound library'),
            icon: 'M4 14v-4M8 17V7M12 20V4M16 17V7M20 14v-4',
          },
          {
            path: '/studio',
            label: text('Backgrounds and logo'),
            icon: 'M4 5h16v14H4zM4 16l5-5 4 4 3-3 4 4M15 8.5v.01',
          },
          {
            path: '/movements',
            label: text('Movements'),
            icon: 'M4 8h15M15 4l4 4-4 4M20 16H5M9 12l-4 4 4 4',
          },
          {
            path: '/scout',
            label: text('Gear Scout'),
            icon: 'M11 4a7 7 0 1 0 0 14a7 7 0 1 0 0-14M20 20l-4-4M8 11h6M11 8v6',
          },
        ],
      },
      {
        title: text('Settings'),
        links: [
          {
            path: '/catalog',
            label: text('Models and brands'),
            icon: 'M5 4h13v16H5zM9 8h5M9 12h5M9 16h5',
          },
          { path: '/emails', label: text('Emails'), icon: 'M3 6h18v12H3zM3 7l9 6 9-6' },
          {
            path: '/admins',
            label: text('Admins'),
            icon: 'M9 11a4 4 0 1 0 0-8a4 4 0 1 0 0 8M2 21v-1a7 7 0 0 1 11-5.7M17 14l1.5 3 3.5.5-2.5 2.4.6 3.4-3.1-1.6-3.1 1.6.6-3.4-2.5-2.4 3.5-.5z',
          },
          {
            path: '/cuenta',
            label: text('My account'),
            icon: 'M12 12a4 4 0 1 0 0-8a4 4 0 1 0 0 8M4 21v-1a8 8 0 0 1 16 0v1',
          },
        ],
      },
    ].map((group) => ({
      ...group,
      links: group.links.filter((link) => link.path !== '/admins' || this.auth.owner()),
    })),
  );
  protected readonly menuOpen = signal(false);
  private readonly more = viewChild.required<ElementRef<HTMLElement>>('more');

  constructor() {
    reloadWithCurrency(() => this.currencies.reload());
    inject(DestroyRef).onDestroy(() => this.todo.leave());
    // On every page, because a client can buy or offer at any time.
    effect(() => {
      if (this.page()) {
        untracked(() => this.todo.look());
      }
    });
  }

  protected async chooseCurrency(code: string): Promise<void> {
    this.error.set(null);
    try {
      await this.reporting.choose(code);
    } catch (error) {
      this.error.set(describeError(error));
    }
  }

  protected lookAgain(): void {
    if (!document.hidden) {
      this.todo.reload();
    }
  }

  protected closeOutside(event: Event): void {
    if (!this.more().nativeElement.contains(event.target as Node)) {
      this.menuOpen.set(false);
    }
  }

  protected async signOut(): Promise<void> {
    // Afterwards nothing could be saved any more.
    if (!(await this.unsaved.mayLeave())) {
      return;
    }
    try {
      await this.auth.signOut();
      await this.router.navigate(['/login']);
    } catch (error) {
      this.error.set(describeError(error));
    }
  }
}
