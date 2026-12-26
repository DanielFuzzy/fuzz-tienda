import { APIRequestContext, Page, expect, test } from '@playwright/test';
import { createHmac } from 'node:crypto';
import { readFileSync } from 'node:fs';
import path from 'node:path';
import { greyPng } from '../png.mjs';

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

test('a scan fills in the form, and only the owner registers', async ({ page }) => {
  await signIn(page);
  await page
    .locator('cv-scan-button input')
    .first()
    .setInputFiles(
      ['cymbal.png', 'whole.png'].map((name) => ({
        name,
        mimeType: 'image/png',
        buffer: readFileSync(PHOTO),
      })),
    );

  // Uploading and analyzing need no further click.
  await expect(page.getByRole('heading', { name: 'What the scan found' })).toBeVisible();
  const line = page.locator('#model-line');
  await expect(line).toHaveValue(/^Scan \d+$/);
  const name = await line.inputValue();
  await expect(page.locator('#finish')).toHaveValue('Brilliant');
  await expect(page.locator('#serial')).toHaveValue('');
  await expect(page.locator('#assessed-grade')).toHaveCount(0);
  await expect(page.getByRole('button', { name: /as main picture/ })).toHaveCount(1);
  await expect(page.getByRole('button', { name: 'Use cymbal.png as main picture' })).toBeVisible();

  await page.locator('#nickname').fill('Scanned');
  await expect(page.getByText('What you type is kept')).toBeVisible();
  const kept = page.waitForResponse((response) =>
    Boolean(response.request().postData()?.includes('Scanned twice')),
  );
  await page.locator('#nickname').fill('Scanned twice');
  await kept;
  await page.reload();
  await expect(page.locator('#nickname')).toHaveValue('Scanned twice');
  await expect(line).toHaveValue(name);

  await page.locator('#model-diameter').fill('18');
  await page.getByRole('button', { name: 'Add model' }).click();
  await expect(page.locator('#model')).toBeVisible();
  await page.getByRole('button', { name: 'Register cymbal' }).click();
  await page.getByRole('link', { name: 'Store it later' }).click();
  await expect(page).toHaveURL(/\/cymbals\/[0-9a-f-]+$/);
  await expect(page.getByRole('heading', { level: 1 })).toContainText(name);
  const media = await page.evaluate(async () => {
    const id = location.pathname.split('/').at(-1);
    return (await fetch(`/api/cymbals/${id}/media`)).json();
  });
  expect(media.find((each: { cover: boolean }) => each.cover).fileName).toBe('whole.png');
  expect(complaints).toEqual([]);
});

/** Has the mail service announce an email, and opens the draft made from it. */
async function openForwarded(page: Page, request: APIRequestContext): Promise<string> {
  await expect(page.getByRole('heading', { name: 'Dashboard' })).toBeVisible();
  const order = `ORDER-${Date.now()}`;
  const body = JSON.stringify({
    type: 'email.received',
    data: { email_id: order },
  });
  const time = Math.floor(Date.now() / 1000);
  const signature = createHmac('sha256', 'for browser tests only')
    .update(`msg_1.${time}.${body}`)
    .digest('base64');
  const announce = (proof: string) =>
    request.post('/api/mail/received', {
      data: body,
      headers: {
        'content-type': 'application/json',
        'svix-id': 'msg_1',
        'svix-timestamp': String(time),
        'svix-signature': proof,
      },
    });
  expect((await announce('v1,wrong')).status()).toBe(401);
  expect((await announce(`v1,${signature}`)).status()).toBe(204);

  const draft = page.getByRole('link', { name: `Fwd: ${order}` });
  await expect(async () => {
    await page.goto('/register');
    await expect(draft).toBeVisible({ timeout: 2000 });
  }).toPass();
  await expect(page.getByText('purchases@vault.test')).toBeVisible();
  await draft.click();
  return order;
}

test('a forwarded email becomes a draft', async ({ page, request }) => {
  await signIn(page);
  const order = await openForwarded(page, request);
  await expect(page.getByText(`Order number: ${order}`).first()).toBeVisible();
  await expect(page.getByRole('heading', { name: 'What the scan found' })).toBeVisible();
  await expect(page.locator('#finish')).toHaveValue('Brilliant');
  await expect(page.locator('cv-draft-panel img')).toHaveCount(1);
  await expect(page.locator('#listing-text')).toHaveValue(/US \$310\.00/);
  await page.getByRole('button', { name: 'Discard this draft' }).click();
  await page.getByRole('button', { name: 'Discard draft' }).click();
  await expect(page).toHaveURL(/\/register$/);
  expect(complaints).toEqual([]);
});

test('a purchase is for sale before it arrives, and its arrival is quick', async ({
  page,
  request,
}) => {
  const inDays = (days: number) =>
    new Date(Date.now() + days * 86_400_000).toLocaleDateString('sv');
  await signIn(page);
  await openForwarded(page, request);
  await expect(page.getByRole('heading', { name: 'What the scan found' })).toBeVisible();
  const name = await page.locator('#model-line').inputValue();
  await page.locator('#model-diameter').fill('18');
  await page.getByRole('button', { name: 'Add model' }).click();
  await expect(page.locator('#model')).toBeVisible();

  // An email about a purchase usually comes before the parcel.
  await expect(page.getByLabel('It has not arrived yet')).toBeChecked();
  await expect(page.getByLabel('Prepare the listing for Facebook too')).toBeChecked();
  await page.locator('#acq-price').fill('300');
  await page.locator('#acq-currency').selectOption('USD');
  await page.locator('#delivery-from').fill(inDays(3));
  await page.locator('#delivery-by').fill(inDays(7));
  await page.getByRole('button', { name: 'Register cymbal' }).click();

  await expect(page).toHaveURL(/\/sales\/[0-9a-f-]+$/);
  await expect(page.getByText('You do not have this cymbal yet.')).toBeVisible();
  await expect(page.locator('#listing-description')).toHaveValue(/^Not here yet: I expect it/);
  await expect(page.locator('.photos img')).toHaveCount(1);
  const listing = page.url();

  await page.goto('/deliveries');
  const card = page.locator('cv-delivery-card').filter({ hasText: name });
  await expect(card).toContainText('Expected in 3 to 7 days');
  await card.getByRole('button', { name: 'It has arrived' }).click();

  await expect(page).toHaveURL(/\/arrived$/);
  await page.locator('#arrival-weight').fill('1480');
  await page.getByRole('button', { name: 'Save the weight' }).click();
  await expect(page.locator('li.done', { hasText: 'Weigh it' })).toBeVisible();
  await page.locator('#assessed-grade').selectOption('GOOD');
  await page.getByRole('button', { name: 'Save assessment' }).click();
  await expect(page.getByText('Assessed since it arrived.')).toBeVisible();
  await expect(page.getByRole('link', { name: 'Find a place' })).toBeVisible();

  await page.goto(listing);
  await page.getByRole('button', { name: 'Update the text' }).click();
  await expect(page.locator('#listing-description')).not.toHaveValue(/Not here yet/);
  await expect(page.getByText('You do not have this cymbal yet.')).toHaveCount(0);
  await page.goto('/deliveries');
  await expect(page.getByRole('heading', { name: 'On their way' })).toBeVisible();
  await expect(card).toHaveCount(0);
  expect(complaints).toEqual([]);
});

test('a cymbal goes from photo and receipt to label, value and archive', async ({
  page,
  browser,
}) => {
  // Every run uses its own model, so it doesn't matter what the database already holds.
  const line = `Line ${Date.now()}`;
  await signIn(page);
  await expect(page.getByRole('heading', { name: 'Dashboard' })).toBeVisible();

  await page.goto('/studio');
  const background = page.getByRole('region', {
    name: 'Background, straight on',
  });
  await background.locator('input[type=file]').setInputFiles({
    name: 'studio.png',
    mimeType: 'image/png',
    buffer: greyPng(1600, 1200, (x: number) => (x / 1600) * 120),
  });
  await expect(background.locator('img')).toBeVisible();
  await page
    .getByRole('region', { name: 'Logo' })
    .locator('input[type=file]')
    .setInputFiles({
      name: 'logo.png',
      mimeType: 'image/png',
      buffer: greyPng(300, 100, () => 90),
    });
  await expect(page.getByRole('region', { name: 'Logo' }).locator('img')).toBeVisible();

  await page.goto('/register');
  await page.getByRole('button', { name: 'Start with a receipt' }).click();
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
  await page.getByRole('link', { name: 'Store it later' }).click();
  await expect(page).toHaveURL(/\/cymbals\/[0-9a-f-]+$/);
  const address = page.url();
  await expect(page.getByRole('heading', { level: 1 })).toContainText(line);
  await expect(page.getByText('receipt.pdf')).toBeVisible();

  await page.getByRole('button', { name: 'Generate a QR label' }).click();
  await expect(page.locator('cv-cymbal-label img, cv-cymbal-label svg').first()).toBeVisible();

  const studio = page.locator('cv-cymbal-studio');
  await studio.getByRole('checkbox', { name: 'cymbal.png' }).check();
  await studio.getByRole('button', { name: 'Cut out the chosen photos' }).click();
  await studio.getByLabel('What it shows').selectOption({ label: 'Front, whole' });
  await studio.getByRole('button', { name: 'Accept cymbal.png' }).click();
  await expect(studio.getByRole('img', { name: 'cymbal.png, finished picture' })).toBeVisible();
  await studio.getByRole('button', { name: 'Approve the picture of cymbal.png' }).click();
  const finished = page.locator('section[aria-labelledby=media-STUDIO] img');
  await expect(finished).toBeVisible();
  await expect
    .poll(() => finished.evaluate((img: HTMLImageElement) => img.naturalWidth))
    .toBeGreaterThan(0);

  const value = page.locator('cv-cymbal-valuation');
  await value.getByRole('button', { name: 'Estimate its value' }).click();
  await value.getByLabel('What it is worth').fill('180');
  await value.locator('#val-currency').selectOption('EUR');
  await value.getByRole('button', { name: 'Save estimate' }).click();
  await expect(value.getByRole('heading', { name: '€180.00' })).toBeVisible();

  // The names of the columns are made up. The real ones come from ZapLister's own template.
  await page.goto('/sales/setup');
  await page.locator('#setup-category').fill('Musical Instruments');
  await page.locator('#setup-folder').fill('/Users/ana/ZapLister');
  await page.locator('input[type=file]').setInputFiles({
    name: 'template.csv',
    mimeType: 'text/csv',
    buffer: Buffer.from('title,price,category,condition,description,photo_folder,photo_urls\n'),
  });
  await expect(page.getByLabel('photo_folder')).toHaveValue('PHOTO_FOLDER');
  await page.getByRole('button', { name: 'Save the setup' }).click();
  await expect(page.getByText('Saved.')).toBeVisible();

  await page.goto(address);
  await page.getByRole('button', { name: 'Put up for sale' }).click();
  await expect(page).toHaveURL(/\/sales\/[0-9a-f-]+$/);
  await expect(page.locator('#listing-title')).toHaveValue(new RegExp(line));
  await expect(page.locator('.photos').first().locator('img')).toHaveCount(1);
  await page.getByRole('button', { name: 'Use €198.00' }).click();
  await page.locator('#listing-condition').selectOption({ label: 'Used, good' });
  await page.getByRole('button', { name: 'Approve for export' }).click();
  await page.getByRole('link', { name: 'Go to the export' }).click();
  const download = page.waitForEvent('download');
  await page.getByRole('button', { name: 'Download for ZapLister' }).click();
  expect((await download).suggestedFilename()).toMatch(/^cymbal-vault-[0-9a-f]{8}\.zip$/);
  await page.getByRole('link', { name: new RegExp(line) }).click();
  await page.getByRole('button', { name: 'It is published' }).click();
  await page.getByRole('button', { name: 'Record: Published' }).click();
  await expect(page.getByRole('button', { name: 'It is sold' })).toBeVisible();
  await page.goto(address);

  // Now a visitor without an account finds it, with its own picture and the approved price only.
  const id = address.split('/').at(-1)!;
  const visitor = await browser.newPage();
  await visitor.goto('/login');
  await visitor.getByRole('link', { name: 'See the collection without signing in' }).click();
  await visitor.getByLabel('Search').fill(line);
  await expect(visitor.getByRole('main').getByRole('status').first()).toContainText('1 cymbal');
  const shown = visitor.locator(`cv-cymbal-row [data-cymbal="${id}"] img`);
  await expect(shown).toHaveAttribute('src', `/api/showroom/cymbals/${id}/front`);
  await expect
    .poll(() => shown.evaluate((img: HTMLImageElement) => img.naturalWidth))
    .toBeGreaterThan(0);
  await visitor.getByRole('link', { name: 'See details' }).click();
  await expect(visitor.getByRole('heading', { level: 1 })).toContainText(line);
  await expect(visitor.getByText('Available to buy')).toBeVisible();
  await expect(visitor.getByText('€198.00').first()).toBeVisible();
  const told = await (await visitor.request.get(`/api/showroom/cymbals/${id}`)).text();
  expect(told).not.toMatch(/:(150|180)\b|receipt|drawer|compartment|X-Amz|payload/i);
  expect((await visitor.request.get(`/api/cymbals/${id}`)).status()).toBe(401);
  expect((await visitor.request.get(`/api/studio/faces?cymbalIds=${id}`)).status()).toBe(401);

  // The server answers this address with the application, not with an error.
  await page.reload();
  await expect(page).toHaveURL(address);
  await expect(page.getByRole('heading', { level: 1 })).toContainText(line);

  await page.getByRole('button', { name: 'Archive', exact: true }).click();
  await page.getByRole('button', { name: 'Archive cymbal' }).click();
  await expect(page.getByRole('button', { name: 'Restore to collection' })).toBeVisible();
  expect((await visitor.request.get(`/api/showroom/cymbals/${id}`)).status()).toBe(404);
  await visitor.close();
  expect(complaints).toEqual([]);
});

test('a cymbal is stored, found, taken out and returned in the drawers', async ({ page }) => {
  const line = `Drawer ${Date.now()}`;
  await signIn(page);
  await expect(page.getByRole('heading', { name: 'Dashboard' })).toBeVisible();

  // Both cases are there from the start, each with eight columns.
  await page.goto('/storage');
  const cases = page.locator('cv-drawer-card');
  await expect(cases).toHaveCount(2);
  await cases.nth(1).getByRole('button', { name: 'Drawer 2' }).click();
  for (const each of [0, 1]) {
    await expect(cases.nth(each).getByRole('button', { name: /^C\d, / })).toHaveCount(8);
  }

  await page.getByRole('main').getByRole('link', { name: 'Add cymbal' }).click();
  await page.getByRole('button', { name: "Add a model that isn't listed" }).click();
  await page.locator('#model-manufacturer').selectOption('new');
  await page.locator('#model-new-manufacturer').fill(`Brand ${line}`);
  await page.locator('#model-line').fill(line);
  await page.locator('#model-name').fill('Crash');
  await page.locator('#model-diameter').fill('18');
  await page.getByRole('button', { name: 'Add model' }).click();
  await expect(page.locator('#model')).toBeVisible();
  await page.locator('#weight').fill('1500');
  await page.locator('#weight-source').selectOption('MEASURED');
  await page.getByRole('button', { name: 'Register cymbal' }).click();

  await expect(page).toHaveURL(/\/storage\/place\//);
  const id = new URL(page.url()).pathname.split('/').at(-1)!;
  const recommended = page.getByRole('button', { name: /^C\d, .*Recommended/ });
  await expect(recommended).toHaveCount(1);
  await expect(recommended).toHaveAttribute('aria-pressed', 'true');
  await expect(page.locator('.cymbal.preview')).toHaveCount(1);
  const [, drawer, column] = /Drawer (\d), C(\d)/.exec(
    await page.locator('#advice-heading').innerText(),
  )!;
  // An 18-inch cymbal belongs outside.
  expect(['1', '2', '7', '8']).toContain(column);
  const load = async () => {
    const all = await page.evaluate(async () => (await fetch('/api/storage/drawers')).json());
    const found = all.drawers[Number(drawer) - 1];
    return {
      drawer: found.load.measuredGrams,
      column: found.compartments[Number(column) - 1].load.cymbals,
      order: found.compartments[Number(column) - 1].cymbals.map((each: { id: string }) => each.id),
    };
  };
  const before = await load();
  expect(before.order).not.toContain(id);

  await page.getByRole('button', { name: "It's there now" }).click();
  await expect(
    page.getByRole('heading', {
      name: `Stored in drawer ${drawer}, C${column}`,
    }),
  ).toBeVisible();
  // The label comes from the same place as everywhere else.
  await expect(page.getByRole('button', { name: 'Generate a QR label' })).toBeVisible();
  await page.getByRole('link', { name: 'See it in the drawer' }).click();
  await page.reload();
  await expect(page.locator(`[data-column="${column}"] [data-cymbal="${id}"]`)).toBeVisible();
  const stored = await load();
  expect(stored.drawer).toBe(before.drawer + 1500);
  expect(stored.column).toBe(before.column + 1);

  const bay = cases
    .nth(Number(drawer) - 1)
    .getByRole('button', { name: new RegExp(`^C${column}, `) });
  // Choosing the column leads into it. Looking around never changes the storage.
  await bay.press('Enter');
  const explorer = page.locator('cv-column-explorer');
  await expect(explorer.locator('.where')).toHaveText(new RegExp(`Drawer ${drawer}.*C${column}`));
  const inRow = explorer.locator('cv-cymbal-row .cymbal');
  await expect(inRow).toHaveCount(stored.column);
  expect(
    await inRow.evaluateAll((all) => all.map((each) => each.getAttribute('data-cymbal'))),
  ).toEqual(stored.order);
  for (let i = stored.order.indexOf(id); i > 0; i--) await page.keyboard.press('ArrowRight');
  await expect(explorer.locator('.quick')).toContainText(line);
  await expect(explorer.locator('.quick')).toContainText('1,500 g');
  await expect(page).toHaveURL(/look=1/);
  await page.goBack();
  await expect(explorer).toHaveCount(0);
  await bay.press('Enter');
  await expect(inRow).toHaveCount(stored.column);
  await page.keyboard.press('Escape');
  await expect(explorer).toHaveCount(0);
  await expect(bay).toBeFocused();
  expect(await load()).toEqual(stored);

  const panel = page.locator('cv-column-panel');
  const whole = panel.getByRole('button', { name: /See the whole column/ });
  if (await whole.isVisible()) await whole.click();
  await expect(panel.getByRole('link', { name: new RegExp(`^Brand ${line}`) })).toBeVisible();
  await expect(panel.getByRole('link', { name: /^Move / })).toBeVisible();
  await panel.getByRole('button', { name: new RegExp(`What to do with .*${line}`) }).click();
  await panel.getByRole('button', { name: 'Take out' }).click();
  await panel.getByLabel('Reason (optional)').fill('A gig');
  await panel.getByRole('button', { name: 'I took it out' }).click();
  const back = page.getByRole('button', {
    name: new RegExp(`${line}.* is back in its place`),
  });
  await expect(back).toBeVisible();
  await expect(page.locator(`[data-cymbal="${id}"]`)).toHaveCount(0);
  expect(await load()).toEqual(before);

  await back.click();
  await expect(page.locator(`[data-cymbal="${id}"]`)).toBeVisible();
  expect(await load()).toEqual(stored);

  await page.goto(`/cymbals/${id}`);
  const place = page.locator('cv-cymbal-drawer');
  await expect(place.getByText(`Drawer ${drawer}, C${column}`).first()).toBeVisible();
  await expect(place.locator('cv-movement-list strong')).toHaveText([
    'Returned',
    'Taken out',
    'Stored',
  ]);
  await expect(place.getByText('A gig')).toBeVisible();
  await page.goto('/movements');
  await expect(page.getByRole('link', { name: new RegExp(line) }).first()).toBeVisible();
  expect(complaints).toEqual([]);
});

test('seven cymbals are registered together, planned together and put away', async ({ page }) => {
  test.setTimeout(120_000);
  const measured = async () => {
    const all = await page.evaluate(async () => (await fetch('/api/storage/drawers')).json());
    return { cymbals: all.load.cymbals, grams: all.load.measuredGrams };
  };
  await signIn(page);
  await expect(page.getByRole('heading', { name: 'Dashboard' })).toBeVisible();
  await page.goto('/register');
  await page.getByRole('link', { name: 'Register several at once' }).click();
  const before = await measured();
  await page.locator('input[type=file]').setInputFiles(
    Array.from({ length: 8 }, (_, i) => ({
      name: `photo-${i + 1}.png`,
      mimeType: 'image/png',
      buffer: readFileSync(PHOTO),
    })),
  );

  // The suggestion can be corrected by hand before anything becomes a cymbal.
  const suggest = page.getByRole('button', { name: 'Let OpenAI sort all photos' });
  await expect(suggest).toBeEnabled({ timeout: 40_000 });
  await suggest.click();
  await expect(page.getByText('The same stain near the bell')).toBeVisible();
  await expect(page.locator('section.group')).toHaveCount(7);
  await page.getByRole('button', { name: 'Select photo-2.png' }).click();
  await page
    .locator('section.group')
    .nth(1)
    .getByRole('button', { name: /^Move the/ })
    .click();
  await expect(page.locator('section.group').nth(1).locator('.photo')).toHaveCount(2);
  await page.getByRole('button', { name: 'These are 7 cymbals. Go on' }).click();
  await expect(page.locator('.sheets li')).toHaveCount(7);
  await expect(page.getByText('Its photos are being read…')).toHaveCount(0, { timeout: 30_000 });

  await page.getByRole('link', { name: 'Check', exact: true }).first().click();
  const sizes = [20, 20, 18, 18, 14, 14, 10];
  for (const [i, inches] of sizes.entries()) {
    await expect(page.getByRole('heading', { level: 1 })).toHaveText(`Check cymbal ${i + 1} of 7`);
    await expect(page.locator('#model-line')).toHaveValue(/^Scan \d+$/);
    await page.locator('#model-name').fill(`Batch ${i} ${Date.now()}`);
    await page.locator('#model-diameter').fill(String(inches));
    await page.getByRole('button', { name: 'Add model' }).click();
    await expect(page.locator('#model')).toBeVisible();
    // The last one was not weighed.
    if (i < 6) {
      await page.locator('#weight').fill(String(1000 + i * 100));
      await page.locator('#weight-source').selectOption('MEASURED');
    }
    await page.getByRole('button', { name: 'Looks right, go on' }).click();
  }

  await expect(page).toHaveURL(/\/bulk\/[0-9a-f-]+\/review$/);
  const places = page.locator('.cards .where');
  await expect(places).toHaveCount(7);
  await expect(page.locator('.cymbal.preview')).toHaveCount(7);
  await expect(page.locator('.cards .weight.unknown')).toHaveCount(1);
  await expect(page.getByText('New cymbals of unknown weight: 1.')).toBeVisible();
  await expect(page.locator('.cards img')).toHaveCount(7);

  // One place is changed, and the others keep theirs.
  const others = (await places.allInnerTexts()).slice(1);
  const first = page.locator('.cards > li').first();
  await first.getByRole('button', { name: /^Change the place of/ }).click();
  await first.getByLabel('Drawer and column').selectOption('2-5');
  await expect(places.first()).toContainText('Drawer 2, C5');
  await expect(first.getByText('You chose this place.')).toBeVisible();
  expect((await places.allInnerTexts()).slice(1).map((each) => each.slice(0, 12))).toEqual(
    others.map((each) => each.slice(0, 12)),
  );
  expect(await measured()).toEqual(before);

  await page.getByRole('button', { name: 'Register 7 cymbals' }).click();
  await expect(page).toHaveURL(/\/storage\/plans\//);
  await expect(page.getByText('0 of 7 are in their place')).toBeVisible();
  expect(await measured()).toEqual(before);
  await page.goto('/storage');
  await page.getByRole('link', { name: 'Show me where' }).first().click();

  await page
    .getByRole('button', { name: /is there now$/ })
    .first()
    .click();
  await expect(page.getByText('1 of 7 are in their place')).toBeVisible();
  expect((await measured()).cymbals).toBe(before.cymbals + 1);
  await page.locator('.tick input').nth(0).check();
  await page.locator('.tick input').nth(1).check();
  await page.getByRole('button', { name: 'The 2 selected are there now' }).click();
  await expect(page.getByText('3 of 7 are in their place')).toBeVisible();
  await page.getByRole('button', { name: 'All 4 are in their places' }).click();
  await expect(page.getByRole('heading', { name: 'Everything is in its place' })).toBeVisible();
  expect(await measured()).toEqual({
    cymbals: before.cymbals + 7,
    grams: before.grams + 7500,
  });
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

test.describe('in a Spanish browser', () => {
  test.use({ locale: 'es-ES' });

  test('starts in Spanish, and the flags switch everything at once', async ({ page }) => {
    await page.goto('/');
    await expect(page.getByRole('button', { name: 'Entrar' })).toBeVisible();
    await page.getByRole('button', { name: 'English' }).click();
    await expect(page.getByRole('button', { name: 'Sign in' })).toBeVisible();
    await signIn(page);
    await page.getByRole('link', { name: 'Collection', exact: true }).click();
    await page.getByLabel('Search').fill('nothing like this');
    await expect(page.getByText('No cymbals match these filters.')).toBeVisible();

    await page.getByRole('button', { name: 'Español' }).click();
    await expect(page.getByText('Ningún platillo coincide con estos filtros.')).toBeVisible();
    await expect(page.getByLabel('Buscar')).toHaveValue('nothing like this');
    await expect(page).toHaveTitle('Colección · Cymbal Vault');

    await page.reload();
    await expect(page.getByRole('heading', { name: 'Colección' })).toBeVisible();
    await expect(page.locator('html')).toHaveAttribute('lang', 'es');
  });
});
