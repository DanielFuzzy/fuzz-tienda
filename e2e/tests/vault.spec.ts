import { Page, expect, test } from '@playwright/test';
import path from 'node:path';

const PHOTO = path.join(__dirname, 'cymbal.png');
const RECEIPT = {
  name: 'receipt.pdf',
  mimeType: 'application/pdf',
  buffer: Buffer.from('%PDF-1.7 a receipt from the shop'),
};

/** Whatever the browser complained about, above all content that the security policy blocked. */
let complaints: string[];

test.beforeEach(({ page }) => {
  complaints = [];
  page.on('response', (response) => {
    if (response.status() >= 400) {
      complaints.push(`${response.status()} ${new URL(response.url()).pathname}`);
    }
  });
  page.on('console', (message) => {
    const failedRequest = message.text().startsWith('Failed to load resource');
    if (message.type() === 'error' && !failedRequest) complaints.push(message.text());
  });
  page.on('pageerror', (error) => complaints.push(error.message));
});

async function signIn(page: Page, address = '/'): Promise<void> {
  await page.goto(address);
  await page.getByLabel('Username').fill('owner');
  await page.getByLabel('Password').fill('vault-dev');
  await page.getByRole('button', { name: 'Sign in' }).click();
}

test('a cymbal goes from photo and receipt to label, value and archive', async ({ page }) => {
  // Every run uses its own model, so it doesn't matter what the database already holds.
  const line = `Line ${Date.now()}`;
  await signIn(page);
  await expect(page.getByRole('heading', { name: 'Dashboard' })).toBeVisible();

  await page.goto('/register');
  await page.getByRole('button', { name: 'Add files' }).click();
  await page.getByLabel('Add photos of the cymbal').setInputFiles(PHOTO);
  await page.getByLabel('Add a receipt or screenshot').setInputFiles(RECEIPT);
  // Uploaded to the bucket, and turned into a preview by libvips.
  const preview = page.locator('cv-draft-panel img');
  await expect(preview).toBeVisible();
  await expect
    .poll(() => preview.evaluate((img: HTMLImageElement) => img.naturalWidth))
    .toBeGreaterThan(0);

  await page.getByRole('button', { name: "Add a model that isn't listed" }).click();
  await page.locator('#model-manufacturer').selectOption('new');
  await page.locator('#model-new-manufacturer').fill(`Brand ${line}`);
  await page.locator('#model-line').fill(line);
  await page.locator('#model-name').fill('Crash');
  await page.locator('#model-diameter').fill('18');
  await page.getByRole('button', { name: 'Add model' }).click();
  await expect(page.locator('#model')).toBeVisible();
  await page.locator('#acq-price').fill('150');
  await page.locator('#acq-currency').selectOption('EUR');
  await page.getByRole('button', { name: 'Register cymbal' }).click();

  await expect(page).toHaveURL(/\/cymbals\/[0-9a-f-]+$/);
  const address = page.url();
  await expect(page.getByRole('heading', { level: 1 })).toContainText(line);
  await expect(page.getByText('receipt.pdf')).toBeVisible();

  await page.getByRole('button', { name: 'Generate a QR label' }).click();
  await expect(page.locator('cv-cymbal-label img, cv-cymbal-label svg').first()).toBeVisible();

  const value = page.locator('cv-cymbal-valuation');
  await value.getByRole('button', { name: 'Estimate its value' }).click();
  await value.getByLabel('What it is worth').fill('180');
  await value.locator('#val-currency').selectOption('EUR');
  await value.getByRole('button', { name: 'Save estimate' }).click();
  await expect(value.getByRole('heading', { name: '€180.00' })).toBeVisible();

  // The server answers this address with the application, not with an error.
  await page.reload();
  await expect(page).toHaveURL(address);
  await expect(page.getByRole('heading', { level: 1 })).toContainText(line);

  await page.getByRole('button', { name: 'Archive', exact: true }).click();
  await page.getByRole('button', { name: 'Archive cymbal' }).click();
  await expect(page.getByRole('button', { name: 'Restore to collection' })).toBeVisible();
  expect(complaints).toEqual([]);
});

test('visitors see nothing, and come back to their page after signing in', async ({
  page,
  request,
}) => {
  expect((await request.get('/api/cymbals')).status()).toBe(401);
  await page.goto('/storage');
  await expect(page).toHaveURL(/\/login/);
  await signIn(page, page.url());
  await expect(page).toHaveURL('/storage');
  await page.getByRole('button', { name: 'Sign out' }).click();
  await expect(page).toHaveURL(/\/login/);
});

test('guessing is slowed down', async ({ page }) => {
  // An address of its own, or the next run would still be locked out.
  await page.setExtraHTTPHeaders({ 'X-Real-IP': `test-${Date.now()}` });
  await page.goto('/login');
  await page.getByLabel('Username').fill('owner');
  await page.getByLabel('Password').fill('wrong');
  const button = page.getByRole('button', { name: 'Sign in' });
  for (let attempt = 0; attempt < 10; attempt++) {
    const answer = page.waitForResponse('**/api/auth/login');
    await button.click();
    expect((await answer).status()).toBe(401);
    await expect(button).toBeEnabled();
  }
  await button.click();
  await expect(page.getByRole('alert')).toContainText('Too many attempts to sign in');
});
