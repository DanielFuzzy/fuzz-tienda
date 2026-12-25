import { Component } from '@angular/core';
import { RouterLink } from '@angular/router';
import { TranslatePipe } from '../../shared/i18n/i18n';

@Component({
  selector: 'cv-not-found',
  imports: [TranslatePipe, RouterLink],
  template: `
    <h1>{{ 'Page not found' | t }}</h1>
    <p>
      {{ "This address doesn't lead anywhere." | t }}
      <a routerLink="/collection">{{ 'Go to the collection' | t }}</a>
    </p>
  `,
})
export class NotFound {}
