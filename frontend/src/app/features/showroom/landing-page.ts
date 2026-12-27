import { httpResource } from '@angular/common/http';
import { Component, computed, inject } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { describeError } from '../../core/api/problem';
import { TranslatePipe } from '../../shared/i18n/i18n';
import { arrange } from './arrangement';
import { DisplayCase } from './display-case';
import { Exhibit } from './showroom.api';

/** Where visitors arrive. Two ways in and nothing else: search, or open the cases. */
@Component({
  selector: 'cv-landing-page',
  imports: [DisplayCase, RouterLink, TranslatePipe],
  templateUrl: './landing-page.html',
  styleUrl: './landing-page.scss',
})
export class LandingPage {
  private readonly router = inject(Router);

  protected readonly describeError = describeError;
  protected readonly exhibits = httpResource<Exhibit[]>(() => '/api/showroom/cymbals');
  /** Null while it isn't known. */
  protected readonly count = computed(() =>
    this.exhibits.hasValue() ? this.exhibits.value().length : null,
  );
  protected readonly preview = computed(
    () => arrange(this.exhibits.hasValue() ? this.exhibits.value() : [])[0],
  );

  protected search(event: Event, text: string): void {
    event.preventDefault();
    void this.router.navigate(['/explore/catalog'], {
      queryParams: { view: 'grid', ...(text.trim() ? { q: text.trim() } : {}) },
    });
  }
}
