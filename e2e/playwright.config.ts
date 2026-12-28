import { defineConfig } from '@playwright/test';

const baseURL = process.env['BASE_URL'] ?? 'http://localhost:8080';

/** Runs against the production image: see "Run the checks" in the README */
export default defineConfig({
  testDir: 'tests',
  timeout: 60_000,
  expect: { timeout: 20_000 },
  // One owner and one database.
  workers: 1,
  use: {
    baseURL,
    // A microphone that beeps, for spoken notes.
    launchOptions: {
      args: ['--use-fake-device-for-media-stream', '--use-fake-ui-for-media-stream'],
    },
    // The tests read the English texts.
    storageState: {
      cookies: [],
      origins: [
        {
          origin: new URL(baseURL).origin,
          localStorage: [{ name: 'cymbal-vault.language', value: 'en' }],
        },
      ],
    },
    screenshot: 'only-on-failure',
    trace: 'retain-on-failure',
  },
});
