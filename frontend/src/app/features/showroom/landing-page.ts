import { httpResource } from '@angular/common/http';
import { Component, computed, inject } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { describeError } from '../../core/api/problem';
import { TranslatePipe } from '../../shared/i18n/i18n';
import { arrange, sizesOf } from './arrangement';
import { DisplayCase } from './display-case';
import { Exhibit, countOf } from './showroom.api';
import { ShowroomVisit } from './wishes';

/** Where visitors arrive. Two ways in and nothing else: search, or open the cases. */
@Component({
  selector: 'cv-landing-page',
  imports: [DisplayCase, RouterLink, TranslatePipe],
  templateUrl: './landing-page.html',
  styleUrl: './landing-page.scss',
})
export class LandingPage {
  private readonly router = inject(Router);

  protected readonly visit = inject(ShowroomVisit);

  protected readonly describeError = describeError;
  protected readonly countOf = countOf;
  protected readonly exhibits = httpResource<Exhibit[]>(() => '/api/showroom/cymbals');
  /** Null while it isn't known. */
  protected readonly count = computed(() =>
    this.exhibits.hasValue() ? this.exhibits.value().length : null,
  );
  /** Both are there, closed, before anybody knows what is in them. */
  protected readonly cases = computed(() =>
    arrange(this.exhibits.hasValue() ? this.exhibits.value() : []).map((contents) => {
      const exhibits = contents.flatMap((each) => each?.exhibits ?? []);
      return { contents, count: exhibits.length, title: exhibits.length ? sizesOf(exhibits) : '' };
    }),
  );

  protected look(box: number, column: number): void {
    void this.router.navigate(['/explore/catalog'], {
      queryParams: { look: `${box + 1}-${column + 1}` },
    });
  }

  protected search(event: Event, text: string): void {
    event.preventDefault();
    void this.router.navigate(['/explore/catalog'], {
      queryParams: { view: 'grid', ...(text.trim() ? { q: text.trim() } : {}) },
    });
  }
}
