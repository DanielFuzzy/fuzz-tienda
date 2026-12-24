import { effect, inject } from '@angular/core';
import { MediaApi, MediaItem } from './media.api';

const POLL_MILLISECONDS = 1500;

/**
 * Reloads a list when one of its pictures has been prepared. Until then it asks only for the state,
 * because every new list has new links and makes the browser load all pictures again.
 */
export function watchProcessing(items: () => MediaItem[], reload: () => void): void {
  const api = inject(MediaApi);
  effect((onCleanup) => {
    const waiting = items().filter((item) => item.status === 'PROCESSING');
    if (!waiting.length) {
      return;
    }
    const timer = setInterval(async () => {
      const states = await Promise.all(
        waiting.map((item) => api.status(item.id).catch(() => null)),
      );
      if (states.some((state) => state && state.status !== 'PROCESSING')) {
        reload();
      }
    }, POLL_MILLISECONDS);
    onCleanup(() => clearInterval(timer));
  });
}
