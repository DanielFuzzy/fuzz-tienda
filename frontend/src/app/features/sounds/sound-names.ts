import { labels } from '../../shared/i18n/i18n';

const BUILT_IN = labels({
  HIHAT_CLOSED: 'sound|Closed',
  HIHAT_PARTIALLY_OPEN: 'sound|Partially open',
  HIHAT_OPEN: 'sound|Open',
  HIHAT_FOOT_CHICK: 'sound|Foot chick',
  RIDE_BOW: 'sound|Bow',
  RIDE_BELL: 'sound|Bell',
  RIDE_EDGE_CRASH: 'sound|Edge / crash',
  CRASH_STRIKE: 'sound|Crash',
  SPLASH_STRIKE: 'sound|Splash',
  CHINA_STRIKE: 'sound|China',
});

/** Those that come with the app are translated. The owner's own are shown as they were written. */
export const soundName = (sound: { key: string; label: string }): string =>
  (BUILT_IN as Record<string, string>)[sound.key] ?? sound.label;
