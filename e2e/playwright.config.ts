import { defineConfig } from '@playwright/test';

/** Runs against the production image: docker compose --profile app up --build --wait */
export default defineConfig({
  testDir: 'tests',
  timeout: 60_000,
  expect: { timeout: 20_000 },
  // One owner and one database.
  workers: 1,
  use: {
    baseURL: process.env['BASE_URL'] ?? 'http://localhost:8080',
    screenshot: 'only-on-failure',
    trace: 'retain-on-failure',
  },
});
