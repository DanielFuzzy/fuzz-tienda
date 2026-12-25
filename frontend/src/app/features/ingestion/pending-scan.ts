import { Injectable } from '@angular/core';

/** Carries chosen photos from the scan button to the page of the new draft. */
@Injectable({ providedIn: 'root' })
export class PendingScan {
  private waiting: { draft: string; photos: File[] } | null = null;

  put(draft: string, photos: File[]): void {
    this.waiting = { draft, photos };
  }

  /** Hands the photos over once. */
  take(draft: string): File[] {
    const photos = this.waiting?.draft === draft ? this.waiting.photos : [];
    this.waiting = null;
    return photos;
  }
}
