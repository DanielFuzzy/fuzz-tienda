import { Component } from '@angular/core';
import { RouterLink } from '@angular/router';

@Component({
  selector: 'cv-not-found',
  imports: [RouterLink],
  template: `
    <h1>Page not found</h1>
    <p>This address doesn't lead anywhere. <a routerLink="/collection">Go to the collection</a></p>
  `,
})
export class NotFound {}
