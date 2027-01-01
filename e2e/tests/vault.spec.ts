import { APIRequestContext, Page, expect, test } from '@playwright/test';
import { createHmac } from 'node:crypto';
import { readFileSync } from 'node:fs';
import path from 'node:path';
import { greyPng } from '../png.mjs';

/** Nothing chosen yet, so everything is in Spanish. The other tests have chosen English. */
const NEW_HERE = { storageState: { cookies: [], origins: [] } };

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

async function signIn(page: Page, address = '/login'): Promise<void> {
  await page.goto(address);
  await page.getByLabel('Email').fill('owner');
  await page.getByLabel('Password').fill('vault-dev');
  await page.getByRole('button', { name: 'Sign in' }).click();
}

const picture = (name: string) => ({
  name,
  mimeType: 'image/png',
  buffer: readFileSync(PHOTO),
});

/** The page of a cymbal shows one of its sections at a time. */
async function openSection(page: Page, name: string): Promise<void> {
  await page
    .getByRole('navigation', { name: 'About this cymbal' })
    .getByRole('link', { name, exact: true })
    .click();
}

async function scan(page: Page, ...names: string[]): Promise<void> {
  await page.locator('cv-scan-button input').first().setInputFiles(names.map(picture));
  await expect(page).toHaveURL(/\/scan\/[0-9a-f-]+$/);
}

/** Replaces what was read, as an owner who knows better. */
async function correct(page: Page, field: string, label: string, value: string): Promise<void> {
  await page.getByRole('button', { name: `Change: ${label}` }).click();
  await page.locator(`#fact-${field}`).fill(value);
}

/** Nothing is registered before the owner has approved what to ask for it. */
async function priceAt(page: Page, amount: string): Promise<void> {
  const price = page.locator('cv-draft-price');
  // Asked for once the owner has stopped typing the size.
  await price.getByLabel('Selling price in MXN').fill(amount, { timeout: 20_000 });
  await price.getByRole('button', { name: 'Save my price' }).click();
  await expect(price.getByText(/Selling price approved/)).toBeVisible();
}

test('cymbals are approved one by one while others are still being read', async ({ page }) => {
  await signIn(page);
  // Two photos of the first cymbal, and one of each of the others.
  await scan(page, 'cymbal.png', 'whole.png', 'c.png', 'd.png', 'e.png');

  // Uploading, sorting and reading need no further click.
  const title = page.getByRole('heading', { level: 2 }).first();
  const approve = page.getByRole('button', { name: 'Approve', exact: true });
  const count = page.locator('.count');
  await expect(approve).toBeVisible({ timeout: 40_000 });
  await expect(count).toHaveText('1 / 4');
  await expect(page.getByText('to approve: 1 · still being read: 3')).toBeVisible();
  // The others are still on their way.
  await page.getByRole('button', { name: /^Cymbal 2:/ }).click();
  await expect(page.getByText(/is reading the photos of this cymbal/)).toBeVisible();
  await page.getByRole('button', { name: /^Cymbal 1:/ }).click();
  const line = page.locator('.row', { hasText: 'Product line' }).locator('strong');
  await expect(line).toHaveText(/^Scan \d+$/);
  const name = await line.innerText();

  // The photos don't tell the size, and nobody makes one up.
  await expect(page.getByText('Still missing: Diameter.')).toBeVisible();
  await expect(approve).toBeDisabled();
  await page.locator('#fact-DIAMETER_INCHES').fill('18');
  await page.getByRole('button', { name: 'Leave out: Serial number' }).click();
  // Nobody offers a used one of this size, so the price comes from that of a new one.
  const price = page.locator('cv-draft-price');
  await expect(price.getByLabel('Selling price in MXN')).toHaveValue('2800', { timeout: 20_000 });
  await expect(price.getByText(/calculated from what a new one costs/)).toBeVisible();
  await expect(page.getByText('Approve a selling price first.')).toBeVisible();
  await expect(approve).toBeDisabled();
  await priceAt(page, '2500');
  await approve.click();

  // The next one comes by itself.
  await expect(title).toHaveText('Cymbal 2');
  await expect(approve).toBeVisible({ timeout: 20_000 });
  await page.getByRole('button', { name: 'Adjust with a note' }).click();
  await page.getByLabel('What is wrong or missing?').fill('It has 20 inches');
  await page.getByRole('button', { name: 'Send, and go on with the next' }).click();
  await expect(title).toHaveText('Cymbal 3');
  await page.getByRole('button', { name: 'Cymbal 2: waits for you' }).click();
  await expect(page.locator('.row', { hasText: 'Diameter' })).toContainText('20″');
  await priceAt(page, '2600');
  await approve.click();

  // What was found is still there after the page was closed.
  await expect(title).toHaveText('Cymbal 3');
  await page.reload();
  for (const number of [3, 4]) {
    await expect(title).toHaveText(`Cymbal ${number}`);
    await page.locator('#fact-DIAMETER_INCHES').fill('14');
    // This size is offered in Mexico. What was found is there before anything is registered.
    await expect(price.getByLabel('Selling price in MXN')).toHaveValue('1600', { timeout: 20_000 });
    await price.getByText('What it is based on').click();
    await expect(price.getByText('Platillo parecido')).toBeVisible();
    await expect(price.getByText(/Puebla/).first()).toBeVisible();
    await expect(approve).toBeDisabled();
    await price.getByRole('button', { name: 'Accept price' }).click();
    await approve.click();
  }

  await expect(page.getByRole('heading', { name: 'All 4 cymbals are registered' })).toBeVisible();
  // Every price is settled, so nothing is left to do after the registration.
  await expect(page.getByRole('button', { name: 'Accept price' })).toHaveCount(0);
  await page.getByRole('link', { name }).first().click();
  await expect(page.getByRole('heading', { level: 1 })).toContainText(name);
  await expect(page.getByText('831204')).toHaveCount(0);
  const media = await page.evaluate(async () => {
    const id = location.pathname.split('/').at(-1);
    return (await fetch(`/api/cymbals/${id}/media`)).json();
  });
  expect(media).toHaveLength(2);
  await openSection(page, 'Money');
  await expect(page.getByText('You want to ask MX$2,500.00.')).toBeVisible();
  expect(media.find((each: { cover: boolean }) => each.cover).fileName).toBe('whole.png');
  expect(complaints).toEqual([]);
});

/** Has the mail service announce an email, and opens the draft made from it. */
async function openForwarded(page: Page, request: APIRequestContext): Promise<string> {
  await expect(page.getByRole('heading', { name: 'Your cases' })).toBeVisible();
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
    await page.goto('/scan');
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
  await expect(page).toHaveURL(/\/scan$/);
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
  await priceAt(page, '3000');
  await page.getByRole('button', { name: 'Register cymbal' }).click();

  await expect(page).toHaveURL(/\/sales\/[0-9a-f-]+$/);
  await expect(page.getByText('You do not have this cymbal yet.')).toBeVisible();
  await expect(page.locator('#listing-description')).toHaveValue(/^Not here yet: I expect it/);
  await expect(page.locator('.photos img')).toHaveCount(1);
  const listing = page.url();

  // The tab counts what is still to come.
  const tab = page.getByRole('navigation').getByRole('link', { name: 'On their way' });
  await tab.click();
  const cards = page.locator('cv-delivery-card');
  const card = cards.filter({ hasText: name });
  await expect(card).toContainText('Expected in 3 to 7 days');
  const coming = await cards.count();
  await expect(tab.locator('.count')).toHaveText(String(coming));
  await card.getByRole('button', { name: 'It has arrived' }).click();

  await expect(page).toHaveURL(/\/arrived$/);
  await expect(tab).toHaveText(coming > 1 ? `On their way ${coming - 1}` : 'On their way');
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
  await expect(page.getByRole('heading', { name: 'Your cases' })).toBeVisible();

  await page.goto('/studio');
  const name = `Room ${line}`;
  await page
    .locator('input[type=file]')
    .first()
    .setInputFiles({
      name: `${name}.png`,
      mimeType: 'image/png',
      buffer: greyPng(1600, 1200, (x: number) => (x / 1600) * 120),
    });
  const background = page.getByRole('region', { name });
  await expect(background.getByText('Switched off.')).toBeVisible();
  await background.getByLabel('The circle is a cymbal of this many inches').fill('20');
  await background.getByRole('button', { name: 'Save and use it' }).click();
  await expect(background.getByText('In use, with true sizes.')).toBeVisible();
  await page
    .getByRole('region', { name: 'Logo' })
    .locator('input[type=file]')
    .setInputFiles({
      name: 'logo.png',
      mimeType: 'image/png',
      buffer: greyPng(300, 100, () => 90),
    });
  await expect(page.getByRole('region', { name: 'Logo' }).locator('img')).toBeVisible();

  await page.goto('/scan');
  await scan(page, 'cymbal.png');
  await page.getByRole('link', { name: 'Open the complete form' }).click();
  await page.getByLabel('Add a receipt or screenshot').setInputFiles(RECEIPT);
  // Uploaded to the bucket, and turned into a preview by libvips.
  const preview = page.locator('cv-draft-panel img');
  await expect(preview).toBeVisible();
  await expect
    .poll(() => preview.evaluate((img: HTMLImageElement) => img.naturalWidth))
    .toBeGreaterThan(0);

  await page.locator('#model-line').fill(line);
  await page.locator('#model-diameter').fill('18');
  await page.getByRole('button', { name: 'Add model' }).click();
  await expect(page.locator('#model')).toBeVisible();
  await page.locator('#acq-price').fill('150');
  await page.locator('#acq-currency').selectOption('EUR');
  await priceAt(page, '3000');
  await page.getByRole('button', { name: 'Register cymbal' }).click();
  await expect(page.getByRole('heading', { name: 'The cymbal is registered' })).toBeVisible();
  await page.getByRole('link', { name: line }).first().click();
  await expect(page).toHaveURL(/\/cymbals\/[0-9a-f-]+$/);
  const address = page.url();
  await expect(page.getByRole('heading', { level: 1 })).toContainText(line);
  await page.getByRole('button', { name: 'Generate a QR label' }).click();
  await expect(page.locator('cv-cymbal-label img, cv-cymbal-label svg').first()).toBeVisible();

  await openSection(page, 'Money');
  await expect(page.getByText('receipt.pdf')).toBeVisible();

  await openSection(page, 'Photos and sound');
  const studio = page.locator('cv-cymbal-studio');
  // The main photo is cut out and put in front of a background without being asked.
  await expect(studio.getByRole('img', { name: 'cymbal.png, finished picture' })).toBeVisible();
  await expect(studio.getByText('Cut out by itself as the front')).toBeVisible();
  await studio.getByText('How it was made').click();
  await expect(studio.getByText('True to size, calculated from the diameter.')).toBeVisible();
  await studio.getByRole('button', { name: 'Approve the picture of cymbal.png' }).click();
  const finished = page.locator('section[aria-labelledby=media-STUDIO] img');
  await expect(finished).toBeVisible();
  await expect
    .poll(() => finished.evaluate((img: HTMLImageElement) => img.naturalWidth))
    .toBeGreaterThan(0);

  await openSection(page, 'Money');
  const value = page.locator('cv-cymbal-valuation');
  await value.getByRole('button', { name: 'Estimate its value' }).click();
  await value.getByLabel('What it is worth').fill('180');
  await value.locator('#val-currency').selectOption('EUR');
  await value.getByRole('button', { name: 'Save estimate' }).click();
  // In pesos as soon as a rate is found. The original stays next to it.
  await expect(value.getByText('€180.00').first()).toBeVisible();
  // One flag for both. This browser reads English, but the amounts start in pesos.
  const pesos = page.getByRole('button', { name: 'MXN · Español' });
  const inDollars = page.getByRole('button', { name: 'USD · English' });
  await expect(page.getByRole('button', { name: 'English', exact: true })).toHaveCount(0);
  await pesos.click();
  await expect(pesos).toHaveAttribute('aria-pressed', 'true');
  await expect(value.getByRole('heading', { name: 'Valor estimado' })).toBeVisible();
  await inDollars.click();
  await expect(inDollars).toHaveAttribute('aria-pressed', 'true');
  await expect(value.getByRole('heading', { name: 'Estimated value' })).toBeVisible();
  await page.reload();
  await expect(inDollars).toHaveAttribute('aria-pressed', 'true');
  await expect(value.getByText('€180.00').first()).toBeVisible();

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
  const visitor = await browser.newPage(NEW_HERE);
  // For sale, but nobody has put it into a case yet.
  expect((await visitor.request.get(`/api/showroom/cymbals/${id}`)).status()).toBe(404);
  await page.goto(`/storage/place/${id}`);
  await page.getByRole('button', { name: "It's there now" }).click();
  await expect(page.getByRole('heading', { name: /^Stored in drawer/ })).toBeVisible();
  await page.goto(address);

  await visitor.goto('/login');
  // Everything is in Spanish until somebody chooses.
  await visitor.getByRole('button', { name: 'English' }).click();
  await visitor.getByRole('link', { name: 'See the collection without signing in' }).click();
  await expect(visitor.getByText(/cymbals? in our collection/)).toBeVisible();

  // The case is closed. Visitors open it, sort it, and go into a column.
  const opener = visitor.getByRole('button', { name: 'Open the case' });
  await expect(opener).toHaveCount(1);
  await expect(visitor.locator('cv-display-case .hit')).toHaveCount(0);
  await opener.click();
  await expect(opener).toHaveCount(0);
  await expect(visitor.locator('.lid')).toBeHidden();
  // There is music now, which can be switched off for good.
  const sound = visitor.getByRole('button', { name: 'Music and sounds' });
  await expect(sound).toHaveAttribute('aria-pressed', 'true');
  await sound.click();
  await visitor.reload();
  await expect(sound).toHaveAttribute('aria-pressed', 'false');
  await visitor.getByRole('button', { name: 'Size', exact: true }).click();
  await visitor.locator('cv-display-case .hit').first().click();
  await expect(visitor).toHaveURL(/\/catalogo\/platillos\?sort=SMALLEST&look=\d$/);
  await expect(visitor.locator('cv-cymbal-row')).toBeVisible();
  // Closing it leads back to the start, and forgets the order.
  await visitor.getByRole('button', { name: 'Close the case' }).click();
  await expect(visitor).toHaveURL('/catalogo');
  await expect(opener).toBeVisible();

  await visitor.getByLabel('Search for a cymbal').fill(`${line} 18"`);
  await visitor.getByLabel('Search for a cymbal').press('Enter');
  await expect(visitor).toHaveURL(/\/catalogo\/platillos\?q=.*&view=grid$/);
  await expect(visitor.locator('.cards li')).toHaveCount(1);
  // Dollars came with English, or the price as it was set if the exchange rates can't be reached.
  const dollars = visitor.getByRole('button', { name: 'USD · English' });
  await expect(dollars).toHaveAttribute('aria-pressed', 'true');
  await expect(visitor.locator('.cards li')).toContainText(/≈ \$[\d,]+|€198\.00/);
  await visitor.getByRole('button', { name: 'MXN · Español' }).click();
  await expect(visitor.locator('html')).toHaveAttribute('lang', 'es');
  await expect(visitor.locator('.cards li')).toContainText(/≈ \$[\d,]+ MXN|198\.00/);
  await dollars.click();
  await visitor.reload();
  await expect(dollars).toHaveAttribute('aria-pressed', 'true');

  // The same search in the case, where only its own column can be opened.
  await visitor.getByRole('button', { name: 'In the case' }).click();
  const column = visitor.locator('cv-display-case .hit');
  await expect(column).toHaveCount(1);
  await column.press('Enter');
  const shown = visitor.locator(`cv-cymbal-row [data-cymbal="${id}"] img`);
  await expect(shown).toHaveAttribute('src', `/api/showroom/cymbals/${id}/front`);
  await expect
    .poll(() => shown.evaluate((img: HTMLImageElement) => img.naturalWidth))
    .toBeGreaterThan(0);
  await visitor.goBack();
  await expect(column).toBeVisible();
  await visitor.goForward();
  await visitor.reload();
  await visitor.getByRole('link', { name: 'See details' }).click();
  await expect(visitor.getByRole('heading', { level: 1 })).toContainText(line);
  await expect(visitor.getByText('Available to buy')).toBeVisible();
  await expect(visitor.getByText(/€198\.00/).first()).toBeVisible();
  const whatsapp = await visitor.getByRole('link', { name: 'WhatsApp' }).getAttribute('href');
  expect(whatsapp).toMatch(/^https:\/\/wa\.me\/15550001111\?text=/);
  expect(new URL(whatsapp!).searchParams.get('text')).toContain(`/catalogo/${id}`);
  await expect(visitor.getByRole('link', { name: 'Messenger' })).toHaveAttribute(
    'href',
    /^https:\/\/m\.me\/fuzz\.example\?text=/,
  );
  await visitor.getByRole('link', { name: 'Back to the collection' }).click();
  await expect(visitor.locator('#wish-text')).toHaveValue(`${line} 18"`);
  // WhatsApp and others read the page without running it.
  const link = await (await visitor.request.get(`/catalogo/${id}`)).text();
  expect(link).toMatch(new RegExp(`og:title" content="[^"]*${line}`));
  expect(link).toContain('Disponible en Fuzz Tienda por 198 EUR.');
  const told = await (await visitor.request.get(`/api/showroom/cymbals/${id}`)).text();
  expect(told).not.toMatch(/:(150|180)\b|receipt|drawer|compartment|X-Amz|payload/i);
  expect((await visitor.request.get(`/api/cymbals/${id}`)).status()).toBe(401);
  expect((await visitor.request.get(`/api/studio/faces?cymbalIds=${id}`)).status()).toBe(401);
  expect((await visitor.request.get('/api/storage/drawers')).status()).toBe(401);

  // The server answers this address with the application, not with an error.
  await page.reload();
  await expect(page).toHaveURL(address);
  await expect(page.getByRole('heading', { level: 1 })).toContainText(line);

  // Sold by hand for less than was asked. The listing ends with it.
  await openSection(page, 'Money');
  await page.getByRole('button', { name: 'Record a sale' }).click();
  await expect(page.getByText('This also ends its listing in the vault.')).toBeVisible();
  await page.locator('#sale-price').fill('170');
  await page.locator('#sale-currency').selectOption('EUR');
  await page.locator('#sale-fees').fill('12.5');
  await page.getByRole('button', { name: 'Save sale' }).click();
  await expect(page.getByRole('heading', { name: 'Sold for €170.00' })).toBeVisible();
  await expect(page.getByText('€157.50 left after the costs you entered.')).toBeVisible();
  await expect(page.getByText('You asked €198.00 at the end.')).toBeVisible();

  // Usual costs and a target belong to one market.
  await page.goto('/sales/markets');
  await page.getByRole('region', { name: 'Mexico' }).getByLabel('Fees, % of the price').fill('10');
  await page
    .getByRole('region', { name: 'Mexico' })
    .getByLabel('Smallest net margin, %')
    .fill('20');
  await page.getByRole('button', { name: 'Save', exact: true }).click();
  await expect(page.getByText('Saved.')).toBeVisible();
  await page.goto(address);
  await openSection(page, 'Money');
  const profit = page.getByRole('region', { name: 'Profit' });
  await expect(profit.getByRole('heading', { name: 'Your sale for €170.00' })).toBeVisible();
  // Bought for 150 €, and 12.50 € of fees.
  await expect(profit.getByText('€7.50 (4.4%)')).toBeVisible();
  await profit.getByRole('button', { name: 'Add an expense' }).click();
  await profit.getByLabel('What for').fill('Polishing');
  await profit.getByLabel('Amount').fill('43.21');
  await profit.getByRole('button', { name: 'Save expense' }).click();
  // The list of expenses is last. The cost in detail, above it, is closed.
  await expect(profit.getByText('Polishing: MX$43.21').last()).toBeVisible();
  expect((await visitor.request.get(`/api/cymbals/${id}/pricing`)).status()).toBe(401);

  // One price is little, and it says so. With two sales the owner accepts it.
  const mexico = page
    .getByRole('region', { name: 'Suggested price' })
    .getByRole('group', { name: 'Mexico' });
  for (const [title, amount] of [
    ['Shop one', '4310'],
    ['Shop two', '4330'],
  ]) {
    await mexico.getByRole('button', { name: 'Enter a market price' }).click();
    await mexico.getByLabel('Price in MXN').fill(amount);
    await mexico.getByLabel('Title or shop').fill(title);
    await mexico.getByRole('button', { name: 'Save market price' }).click();
    await expect(mexico.getByText(title)).toBeVisible();
    await mexico.getByRole('button', { name: /^Suggest/ }).click();
    if (title === 'Shop one') {
      await expect(mexico.getByText(/Only one or two prices are known/)).toBeVisible();
    }
  }
  await expect(mexico.getByText('MX$4,320.00', { exact: true })).toBeVisible();
  await mexico.getByRole('button', { name: 'Accept price' }).click();
  await expect(mexico.getByText('You want to ask MX$4,320.00.')).toBeVisible();
  expect((await visitor.request.get(`/api/cymbals/${id}/price-suggestions`)).status()).toBe(401);

  // Sales from before the vault are pasted, and saved one by one.
  await page.goto('/sales/past');
  await page
    .getByLabel('Rows copied from your spreadsheet')
    .fill(`Ride ZBT 21\t1/10/2207\t25/03/2024\t$0\t1234$\nPedal Pearl\t\t25/03/2024\t\t700`);
  await page.getByRole('button', { name: 'Read the rows' }).click();
  await expect(page.getByText('1 left to check')).toBeVisible();
  await expect(page.getByText('A date in the list can’t be right')).toBeVisible();
  await expect(page.getByLabel('Bought on (optional)')).toHaveValue('');
  await page.getByRole('button', { name: 'Approve this sale' }).click();
  await expect(page.getByText('Every sale of this list is checked.')).toBeVisible();
  await expect(page.getByText(/ZBT Ride 21″ · MX\$1,234\.00/)).toBeVisible();
  expect((await visitor.request.get('/api/past-sales')).status()).toBe(401);
  await page.goto(address);

  const afterwards = await visitor.request.get(`/api/showroom/cymbals/${id}`);
  expect(await afterwards.text()).not.toMatch(/:(170|157\.5|12\.5|43\.21|43[123]0)\b/);
  expect((await visitor.request.get(`/api/cymbals/${id}/sales`)).status()).toBe(401);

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
  await expect(page.getByRole('heading', { name: 'Your cases' })).toBeVisible();

  // Both cases are there from the start, each with eight columns.
  await page.goto('/storage');
  const cases = page.locator('cv-drawer-card');
  await expect(cases).toHaveCount(2);
  for (const each of [0, 1]) {
    await expect(cases.nth(each).getByRole('button', { name: /^C\d, / })).toHaveCount(8);
  }

  await scan(page, 'cymbal.png');
  await correct(page, 'PRODUCT_LINE', 'Product line', line);
  await page.locator('#fact-DIAMETER_INCHES').fill('18');
  await page.locator('#fact-WEIGHT_GRAMS').fill('1500');
  await page.getByLabel('It was weighed, this is not an estimate').check();
  await priceAt(page, '2000');
  await page.getByRole('button', { name: 'Approve', exact: true }).click();
  const registered = await page.getByRole('link', { name: line }).getAttribute('href');
  await page.goto(registered!.replace('/cymbals/', '/storage/place/'));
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
  await expect(page).toHaveURL(/\/storage\?drawer=/);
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
  await expect(
    panel.getByRole('link', { name: new RegExp(`^Stand-in Cymbals ${line}`) }),
  ).toBeVisible();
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
  await openSection(page, 'Place');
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

test('a cymbal is photographed in a studio, recorded, and heard by a visitor', async ({
  page,
  browser,
  context,
}) => {
  test.setTimeout(120_000);
  await context.grantPermissions(['microphone']);
  const line = `Loud ${Date.now()}`;
  await signIn(page);
  await expect(page.getByRole('heading', { name: 'Your cases' })).toBeVisible();
  await page.goto('/scan');
  // Large enough for a studio, unlike the usual test photo.
  const shade = (x: number, y: number) => {
    const distance = Math.hypot(x - 1000, y - 750);
    // The hole, the grooves, and a wall.
    return distance < 16 ? 5 : distance < 600 ? 110 + 40 * Math.sin(distance / 6) : 235;
  };
  await page
    .locator('cv-scan-button input')
    .first()
    .setInputFiles({
      name: 'large.png',
      mimeType: 'image/png',
      buffer: greyPng(2000, 1500, shade),
    });
  await expect(page).toHaveURL(/\/scan\/[0-9a-f-]+$/);
  await page.getByRole('link', { name: 'Open the complete form' }).click();
  await page.locator('#model-line').fill(line);
  await page.locator('#model-diameter').fill('16');
  await page.getByRole('button', { name: 'Add model' }).click();
  await priceAt(page, '2000');
  await page.getByRole('button', { name: 'Register cymbal' }).click();
  await expect(page.getByRole('heading', { name: 'The cymbal is registered' })).toBeVisible();
  await page.getByRole('link', { name: line }).first().click();
  await expect(page).toHaveURL(/\/cymbals\/[0-9a-f-]+$/);
  const address = page.url();
  const id = address.split('/').at(-1)!;
  await page.goto(`/storage/place/${id}`);
  await page.getByRole('button', { name: "It's there now" }).click();
  await expect(page.getByRole('heading', { name: /^Stored in drawer/ })).toBeVisible();
  await page.goto(address);
  await openSection(page, 'Photos and sound');
  await expect(page.locator('cv-cymbal-studio').getByText('Cut out by itself')).toBeVisible();
  await page.reload();

  // The room is painted by the stand-in. The cymbal is the one of the photo.
  const shoot = page.locator('cv-cymbal-shoots');
  await shoot.getByRole('button', { name: 'Dark premium studio' }).click();
  await expect(shoot.getByLabel('Main picture')).toHaveValue(/.+/);
  await expect(shoot.getByText('No accepted photo shows this').first()).toBeVisible();
  await shoot.getByText('Have a new one painted by AI').click();
  await shoot.getByRole('button', { name: 'Make the pictures' }).click();
  await shoot.getByRole('button', { name: 'Approve Main picture' }).click({ timeout: 60_000 });
  // The test photo was taken from straight above, and the owner is told.
  await expect(shoot.getByText('A better angle is missing').first()).toBeVisible();
  await shoot.getByRole('button', { name: 'Approve Sound scene' }).click({ timeout: 60_000 });

  // Exactly what belongs to a crash. The microphone of the browser beeps.
  const sounds = page.locator('cv-cymbal-sounds');
  await expect(sounds.locator('.slot')).toHaveCount(1);
  await expect(sounds.getByText('No recordings')).toBeVisible();
  await sounds.getByRole('button', { name: 'Record Crash' }).click();
  await expect(sounds.getByRole('timer')).toHaveText('3 s');
  await sounds.getByRole('button', { name: 'Stop recording' }).click();
  await expect(sounds.getByText('No recordings')).toBeVisible();
  await sounds.getByRole('button', { name: 'Use this recording' }).click();
  await expect(sounds.getByText('Waits for your approval')).toBeVisible({ timeout: 40_000 });
  await sounds.getByText('How it was recorded').click();
  await expect(sounds.getByLabel('Microphone', { exact: true })).toHaveValue('');

  // Approved, but the picture is not published and the sound not approved: visitors see neither.
  const visitor = await browser.newPage({
    ...NEW_HERE,
    viewport: { width: 390, height: 844 },
  });
  const told = async () => (await visitor.request.get(`/api/showroom/cymbals/${id}`)).json();
  expect(await told()).toMatchObject({ stage: null, sounds: [] });
  await visitor.goto(`/catalogo/${id}`);
  await expect(visitor.getByRole('heading', { level: 1 })).toContainText(line);
  await expect(visitor.getByRole('button', { name: 'Sonido', exact: true })).toHaveCount(0);

  await shoot.getByRole('button', { name: 'Show the approved ones to visitors' }).click();
  await expect(shoot.getByText('Visitors see it').first()).toBeVisible();
  await sounds.getByRole('button', { name: 'Approve Crash' }).click();
  await expect(sounds.getByText('Visitors hear it').first()).toBeVisible();
  await expect(sounds.getByText('Ready', { exact: true })).toBeVisible();

  await visitor.reload();
  await visitor.getByRole('button', { name: 'Sonido', exact: true }).click();
  const card = visitor.locator('cv-presentation-card');
  await expect(card.locator('.choices button')).toHaveText(['Crash']);
  for (const layer of ['.room', '.cymbal', '.mount']) {
    await expect
      .poll(() => card.locator(layer).evaluate((img: HTMLImageElement) => img.naturalWidth))
      .toBeGreaterThan(0);
  }
  await card.getByRole('button', { name: 'Golpear: Crash' }).click();
  await expect(card.locator('.sounding')).toBeVisible();
  await expect(card.locator('.time')).toHaveText(/^0:0[1-9] \//);
  // Nothing sticks out, also on the smallest phones.
  for (const width of [390, 360]) {
    await visitor.setViewportSize({ width, height: 844 });
    expect(
      await visitor.evaluate(() => document.documentElement.scrollWidth - innerWidth),
    ).toBeLessThanOrEqual(0);
  }
  const { sounds: heard } = await told();
  const file = `/api/showroom/cymbals/${id}/sounds/${heard[0].id}`;
  const part = await visitor.request.get(file, { headers: { range: 'bytes=0-9' } });
  expect([part.status(), (await part.body()).length]).toEqual([206, 10]);
  for (const secret of [`/api/cymbals/${id}/sounds`, `/api/cymbals/${id}/shoots`, '/api/sounds']) {
    expect((await visitor.request.get(secret)).status()).toBe(401);
  }

  // The owner drags where it is struck, and visitors get it like that.
  await sounds.getByRole('button', { name: 'Set the hit points' }).click();
  const board = sounds.locator('cv-strike-board');
  await expect
    .poll(() => board.locator('img').evaluate((img: HTMLImageElement) => img.naturalWidth))
    .toBeGreaterThan(0);
  const point = board.getByRole('button', { name: 'Hit point Crash' });
  await point.scrollIntoViewIfNeeded();
  const face = (await board.locator('.face').boundingBox())!;
  await point.hover();
  await page.mouse.down();
  await page.mouse.move(face.x + face.width * 0.4, face.y + face.height * 0.5, { steps: 4 });
  await page.mouse.move(face.x + face.width * 0.3, face.y + face.height * 0.35, { steps: 4 });
  await page.mouse.up();
  await sounds.getByRole('button', { name: 'Save the hit points' }).click();
  await expect(sounds.getByRole('button', { name: 'Back to the usual points' })).toBeVisible();
  const [moved] = (await told()).sounds;
  expect(moved.x).toBeCloseTo(0.3, 1);
  expect(moved.y).toBeCloseTo(0.35, 1);

  await sounds.getByRole('button', { name: 'Reject Crash' }).click();
  await expect(sounds.getByText('Rejected', { exact: true })).toBeVisible();
  expect((await visitor.request.get(file)).status()).toBe(404);

  await page.goto('/sounds');
  await page.getByLabel('Search').fill(line);
  await expect(page.locator('main li')).toHaveCount(1);
  await expect(page.locator('main li')).toContainText('Incomplete');
  await visitor.close();
  expect(complaints).toEqual([]);
});

test('a note is spoken before the scan and reaches the cymbals', async ({ page, context }) => {
  await context.grantPermissions(['microphone']);
  await signIn(page);
  await expect(page.getByRole('heading', { name: 'Your cases' })).toBeVisible();
  await page.goto('/scan');
  const note = page.getByLabel('Note for this scan (optional)');
  await note.fill('Bought together.');
  await page.getByRole('button', { name: 'Speak the note' }).click();
  await expect(page.getByText('0:01')).toBeVisible();
  await expect(page.locator('cv-scan-button input')).toBeDisabled();
  await page.getByRole('button', { name: 'Stop recording' }).click();
  await expect(note).toHaveValue('Bought together.\nAll from the seventies');

  // With the note given beforehand, the scan starts by itself as ever.
  await scan(page, 'cymbal.png');
  await expect(page.getByText('Your note for this scan:')).toBeVisible({ timeout: 40_000 });
  await expect(page.getByText('From the seventies', { exact: true })).toBeVisible();

  // Begun while the photos are on their way, it holds the start.
  await page.goto('/storage');
  await page.route('**/api/batches/*/files', async (route) => {
    await new Promise((resolve) => setTimeout(resolve, 1500));
    await route.continue();
  });
  await scan(page, 'whole.png');
  await note.fill('The writing is worn off.');
  const start = page.getByRole('button', { name: 'Start the scan' });
  await expect(start).toBeVisible();
  await expect(page.getByRole('button', { name: 'Approve', exact: true })).toHaveCount(0);
  await start.click();
  await expect(page.getByText('“The writing is worn off.”')).toBeVisible({ timeout: 40_000 });
  expect(complaints).toEqual([]);
});

test('seven cymbals are scanned together, planned together and put away', async ({ page }) => {
  test.setTimeout(120_000);
  const measured = async () => {
    const all = await page.evaluate(async () => (await fetch('/api/storage/drawers')).json());
    return { cymbals: all.load.cymbals, grams: all.load.measuredGrams };
  };
  await signIn(page);
  await expect(page.getByRole('heading', { name: 'Your cases' })).toBeVisible();
  const before = await measured();
  await scan(page, ...Array.from({ length: 8 }, (_, i) => `photo-${i + 1}.png`));

  // A photo in the wrong place is moved, and both cymbals are read again.
  const title = page.getByRole('heading', { level: 2 }).first();
  await expect(title).toHaveText('Cymbal 1', { timeout: 60_000 });
  await page.getByRole('button', { name: 'A photo shows another cymbal' }).click();
  await page.getByRole('button', { name: 'Select photo-2.png' }).click();
  await page.getByRole('button', { name: 'They show a cymbal of its own' }).click();
  await expect(page.locator('.count')).toHaveText(/\/ 8$/);
  await page.getByRole('button', { name: /^Cymbal 8/ }).click();
  await expect(title).toHaveText('Cymbal 8');
  await page.getByRole('button', { name: 'Remove this cymbal' }).click({ timeout: 40_000 });
  await page.getByRole('button', { name: 'Yes, remove it with its photos' }).click();
  await expect(page.locator('.count')).toHaveText(/\/ 7$/);

  const sizes = [20, 20, 18, 18, 14, 14, 10];
  for (const [i, inches] of sizes.entries()) {
    await page.getByRole('button', { name: new RegExp(`^Cymbal ${i + 1}:`) }).click();
    await expect(title).toHaveText(`Cymbal ${i + 1}`);
    await page.locator('#fact-DIAMETER_INCHES').fill(String(inches), { timeout: 40_000 });
    // The last one was not weighed.
    if (i < 6) {
      await page.locator('#fact-WEIGHT_GRAMS').fill(String(1000 + i * 100));
      await page.getByLabel('It was weighed, this is not an estimate').check();
    } else {
      // Its weight was found on the web and only needs the approval.
      await expect(page.locator('#fact-WEIGHT_GRAMS')).toHaveValue('300', { timeout: 20_000 });
      await expect(page.locator('cv-weight-reasons')).toContainText('maker.test');
    }
    await priceAt(page, '2000');
    await page.getByRole('button', { name: 'Approve', exact: true }).click();
    await expect(page.locator('.dot.done')).toHaveCount(i < 6 ? i + 1 : 0);
  }
  expect(await measured()).toEqual(before);

  await page.getByRole('link', { name: 'See where they go' }).click();
  await expect(page).toHaveURL(/\/storage\/plans\//);
  await expect(page.getByText('0 of 7 are in their place')).toBeVisible();
  await expect(page.locator('.cymbal.preview')).toHaveCount(7);
  await expect(page.getByText('New cymbals of unknown weight')).toHaveCount(0);
  expect(await measured()).toEqual(before);
  const plan = page.url();
  await page.goto('/storage');
  await expect(page.getByText(/Registered cymbals still to be put away: \d+/)).toBeVisible();
  await page.goto(plan);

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
  await page.goto('/collection');
  await expect(page).toHaveURL(/\/login/);
  await signIn(page, page.url());
  await expect(page).toHaveURL('/collection');
  await page.getByRole('button', { name: 'Sign out' }).click();
  await expect(page).toHaveURL(/\/login/);
});

test.describe('for a new visitor', () => {
  test.use(NEW_HERE);

  test('the shop greets visitors in Spanish, also on a phone', async ({ page }) => {
    await page.setViewportSize({ width: 360, height: 740 });
    // The bare address leads here, and so do links that were shared earlier.
    await page.goto('/');
    await expect(page).toHaveURL('/catalogo');
    await page.goto('/explore/catalog?view=grid');
    await expect(page).toHaveURL('/catalogo/platillos?view=grid');
    for (const address of ['/catalogo', '/catalogo/platillos', '/catalogo/platillos?view=grid']) {
      await page.goto(address);
      await expect(page.locator('html')).toHaveAttribute('lang', 'es');
      await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
      // Nothing of the private application, and nothing that has to be pushed sideways.
      await expect(page.getByRole('navigation')).toHaveCount(0);
      expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBe(360);
    }
    await page.goto('/catalogo');
    await expect(page.getByRole('heading', { level: 1 })).toHaveText(
      'Encuentra tu próximo platillo.',
    );
  });
});

/** The bar over the shop never grows into a second line, on any screen and in either language. */
async function expectOneLineBar(page: Page): Promise<void> {
  for (const width of [320, 360, 375, 390, 430, 600, 641, 768, 1280]) {
    await page.setViewportSize({ width, height: 800 });
    const bar = page.locator('cv-showroom-frame header');
    await expect(bar).toBeVisible();
    const shape = await bar.evaluate((header) => {
      const box = header.getBoundingClientRect();
      const parts = [...header.children].map((each) => each.getBoundingClientRect());
      return {
        height: box.height,
        inside: parts.every((part) => part.top >= box.top && part.bottom <= box.bottom),
        right: Math.max(...parts.map((part) => part.right)),
        page: document.documentElement.scrollWidth,
      };
    });
    expect(shape.height, `height at ${width} px`).toBe(68);
    expect(shape.inside, `one line at ${width} px`).toBe(true);
    expect(shape.right, `fits at ${width} px`).toBeLessThanOrEqual(width);
    expect(shape.page, `nothing sideways at ${width} px`).toBe(width);
  }
}

test.describe('the bar over the shop', () => {
  test.use(NEW_HERE);

  test('stays one line for visitors and for the owner', async ({ page }) => {
    await page.goto('/catalogo');
    await expect(page.getByRole('link', { name: 'Entrar' })).toBeVisible();
    await expectOneLineBar(page);
    await page.getByRole('button', { name: 'USD · English' }).click();
    await expect(page.getByRole('link', { name: 'Sign in' })).toBeVisible();
    await expectOneLineBar(page);

    await page.setViewportSize({ width: 1280, height: 800 });
    await signIn(page);
    await expect(page).not.toHaveURL(/\/login/);
    await page.goto('/catalogo');
    await expect(page.getByRole('link', { name: 'My application' })).toBeVisible();
    await expectOneLineBar(page);
    await page.getByRole('button', { name: 'MXN · Español' }).click();
    await expect(page.getByRole('link', { name: 'Mi aplicación' })).toBeVisible();
    await expectOneLineBar(page);
  });
});

test('a visitor finds a gift in a case, and the owner hands it over', async ({ page, browser }) => {
  await signIn(page, '/collection');
  // The page to sign in has a heading too, so any heading would not be enough.
  await expect(page.getByRole('heading', { name: 'Collection', exact: true })).toBeVisible();
  // The test before has put cymbals into the cases. Without any, there would be nothing to open.
  const shown = await (await page.request.get('/api/showroom/cymbals')).json();
  expect(shown.length).toBeGreaterThan(0);

  const name = `Plumilla ${Date.now()}`;
  await page.goto('/gifts');
  await page.getByRole('button', { name: 'New gift' }).click();
  await page.getByLabel('Name').fill(name);
  await page.getByLabel('How many there are').fill('1');
  await page.getByLabel('Section').selectOption('8');
  await expect(page.locator('cv-gift-form [data-gift]')).toBeVisible();
  await page.getByRole('button', { name: 'Save', exact: true }).click();
  const gift = page.getByRole('region', { name });
  await expect(gift).toContainText('Not started yet');

  // A phone, in Spanish.
  const phone = await browser.newContext({
    ...NEW_HERE,
    viewport: { width: 360, height: 740 },
    hasTouch: true,
    isMobile: true,
  });
  const visitor = await phone.newPage();
  await visitor.goto('/catalogo/platillos');
  await expect(visitor.locator('cv-display-case').first()).toBeVisible();
  await expect(visitor.locator('[data-gift]')).toHaveCount(0);
  await gift.getByRole('button', { name: 'Place it in the case' }).click();
  await expect(gift).toContainText('Can be found now');

  await visitor.reload();
  await expect(visitor.locator('[data-gift]')).toHaveCount(1);
  // It lies in the case, which is still closed.
  await visitor.getByRole('button', { name: 'Abrir el estuche' }).tap();
  await visitor.locator('.hit[data-section="7"]').tap();
  await expect(visitor.locator('cv-gift-find .message')).toHaveCount(0);
  const object = visitor.getByRole('button', {
    name: /^Aquí hay algo pequeño\. Tómalo/,
  });
  await expect(object).toBeVisible();
  // The column arrives with a zoom from less than a third of its size, and the page scrolls to it.
  // So wait for the end, and measure both at the same moment.
  const lying = await visitor.locator('.look').evaluate(async (look) => {
    await Promise.all(look.getAnimations().map((each) => each.finished));
    const { width, height, bottom } = look.querySelector('.object')!.getBoundingClientRect();
    const row = look.querySelector('cv-cymbal-row')!.getBoundingClientRect();
    return { smallest: Math.min(width, height), below: bottom - row.bottom };
  });
  expect(lying.smallest).toBeGreaterThanOrEqual(44);
  expect(lying.below).toBeLessThanOrEqual(0);
  await object.tap();
  const message = visitor.locator('cv-gift-find .message');
  await expect(message).toContainText(`¡Encontraste un regalo: ${name}!`);
  const code = await message.locator('.code').innerText();
  expect(code).toMatch(/^FUZZ-[A-Z2-9]{5}$/);
  expect(await visitor.evaluate(() => document.documentElement.scrollWidth)).toBe(360);

  // It is remembered, and nobody else sees the last one.
  await visitor.reload();
  await visitor.getByRole('button', { name: `Tu regalo: ${name}` }).tap();
  await expect(message).toContainText(code);
  const other = await browser.newContext();
  expect(await (await other.request.get('/api/showroom/gifts')).json()).toEqual([]);
  expect((await other.request.get('/api/gifts')).status()).toBe(401);
  await other.close();

  await page.reload();
  await page.getByLabel('Code from the message').fill(code.slice(5).toLowerCase());
  const find = page.locator('.claims li');
  await expect(find).toHaveCount(1);
  await find.getByRole('button', { name: 'They buy: confirm' }).click();
  await find.getByRole('button', { name: 'Handed over' }).click();
  await expect(gift).toContainText('0 left of 1 · 0 reserved · 1 handed over');
  await phone.close();
  expect(complaints).toEqual([]);
});

test('labels in the photos are assigned with the registration', async ({ page }) => {
  await signIn(page);
  await expect(page.getByRole('heading', { name: 'Your cases' })).toBeVisible();
  /** Two labels from a sheet, and a photo of the back of a cymbal with each of them. */
  const labels: { payload: string; photo: string }[] = await page.evaluate(async () => {
    const token = /XSRF-TOKEN=([^;]+)/.exec(document.cookie)![1];
    const made = await fetch('/api/qr-labels/generated', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', 'X-XSRF-TOKEN': token },
      body: JSON.stringify({ count: 2 }),
    });
    const all: { id: string; payload: string }[] = await made.json();
    return Promise.all(
      all.map(async ({ id, payload }) => {
        const sticker = new Image(1000, 1000);
        sticker.src = `/api/qr-labels/${id}/image.svg`;
        await sticker.decode();
        const paper = document.createElement('canvas');
        paper.width = 1800;
        paper.height = 2400;
        const pen = paper.getContext('2d')!;
        pen.fillStyle = '#8a7a55';
        pen.fillRect(0, 0, paper.width, paper.height);
        pen.translate(1200, 1500);
        pen.rotate(0.3);
        pen.drawImage(sticker, 0, 0, 230, 230);
        return { payload, photo: paper.toDataURL('image/png').split(',')[1] };
      }),
    );
  });
  const back = (index: number) => ({
    name: `back-${index + 1}.png`,
    mimeType: 'image/png',
    buffer: Buffer.from(labels[index].photo, 'base64'),
  });
  // The first two show one cymbal, and the last one another.
  await page
    .locator('cv-scan-button input')
    .first()
    .setInputFiles([picture('front.png'), back(0), back(1)]);

  const title = page.getByRole('heading', { level: 2 }).first();
  const label = page.locator('cv-draft-label');
  for (const index of [0, 1]) {
    await expect(title).toHaveText(`Cymbal ${index + 1}`, { timeout: 40_000 });
    await expect(label).toContainText(labels[index].payload, { timeout: 40_000 });
    await expect(label).toContainText(`Found in back-${index + 1}.png`);
    await expect(label).toContainText('Will be assigned on registration');
    await expect(label).not.toContainText(labels[1 - index].payload);
    await page.locator('#fact-DIAMETER_INCHES').fill(String(14 + 2 * index));
    await priceAt(page, '2000');
    await page.getByRole('button', { name: 'Approve', exact: true }).click();
  }
  await expect(page.getByRole('heading', { name: 'All 2 cymbals are registered' })).toBeVisible();

  // Nobody has scanned anything, and each label already leads to its cymbal.
  for (const index of [0, 1]) {
    await page.goto(new URL(labels[index].payload).pathname);
    await expect(page).toHaveURL(/\/cymbals\/[0-9a-f-]+$/);
    const inches = await page.evaluate(async () => {
      const id = location.pathname.split('/').at(-1);
      return (await (await fetch(`/api/cymbals/${id}`)).json()).model.diameterInches;
    });
    expect(inches).toBe(14 + 2 * index);
  }
  expect(complaints).toEqual([]);
});

/** How bright the left edge of a picture on the page is, from 0 to 255. */
async function leftEdge(page: Page, selector: string): Promise<number> {
  const shot = (await page.locator(selector).screenshot()).toString('base64');
  return page.evaluate(async (png) => {
    const bytes = Uint8Array.from(atob(png), (each) => each.charCodeAt(0));
    const picture = await createImageBitmap(new Blob([bytes], { type: 'image/png' }));
    const canvas = document.createElement('canvas');
    canvas.width = picture.width;
    canvas.height = picture.height;
    const pen = canvas.getContext('2d')!;
    pen.drawImage(picture, 0, 0);
    return pen.getImageData(picture.width / 10, picture.height / 2, 1, 1).data[0];
  }, shot);
}

test('a photo that is upside down is turned with one click', async ({ page }) => {
  await signIn(page);
  await expect(page.getByRole('heading', { name: 'Your cases' })).toBeVisible();
  await page
    .locator('cv-scan-button input')
    .first()
    .setInputFiles({
      name: 'front.png',
      mimeType: 'image/png',
      buffer: greyPng(600, 600, (x: number) => (x < 300 ? 20 : 230)),
    });
  // Nobody could tell, so the owner is asked, and nothing else had to wait for the answer.
  const card = page.locator('cv-scan-card');
  await expect(card.getByText('Is this photo the right way up?')).toBeVisible({ timeout: 40_000 });
  const main = 'cv-scan-card .main img';
  await expect.poll(() => leftEdge(page, main)).toBeLessThan(60);
  await card.getByRole('button', { name: 'Turn front.png by 180°' }).click();
  await expect(card.getByText('Turned by you. The original is unchanged.')).toBeVisible({
    timeout: 20_000,
  });
  await expect.poll(() => leftEdge(page, main)).toBeGreaterThan(190);
  await card.getByRole('button', { name: 'Turn front.png by 180°' }).click();
  await expect.poll(() => leftEdge(page, main), { timeout: 20_000 }).toBeLessThan(60);
  expect(complaints).toEqual([]);
});

/** Gives the page a camera that sees a sheet of paper. Whatever is held in front of it is drawn there. */
async function giveCamera(page: Page): Promise<void> {
  await page.addInitScript(() => {
    const paper = document.createElement('canvas');
    paper.width = 1440;
    paper.height = 1080;
    const pen = paper.getContext('2d')!;
    let held: HTMLImageElement | null = null;
    const draw = () => {
      pen.fillStyle = '#8a7a55';
      pen.fillRect(0, 0, paper.width, paper.height);
      // As large as a label of 30 mm that is 18 cm away.
      if (held) pen.drawImage(held, 620, 440, 200, 200);
    };
    setInterval(draw, 50);
    Object.assign(window, {
      hold: async (address: string) => {
        const picture = new Image(1000, 1000);
        picture.src = address;
        await picture.decode();
        held = picture;
      },
    });
    navigator.mediaDevices.getUserMedia = async () => {
      draw();
      return paper.captureStream(20);
    };
  });
}

test('a scanned label opens its cymbal and tells where it is now', async ({ page }) => {
  const line = `Scan ${Date.now()}`;
  await giveCamera(page);
  await signIn(page);
  await expect(page.getByRole('heading', { name: 'Your cases' })).toBeVisible();
  await scan(page, 'cymbal.png');
  await correct(page, 'PRODUCT_LINE', 'Product line', line);
  await page.locator('#fact-DIAMETER_INCHES').fill('18');
  await priceAt(page, '2000');
  await page.getByRole('button', { name: 'Approve', exact: true }).click();
  const profile = (await page.getByRole('link', { name: line }).getAttribute('href'))!;

  /** A label from a sheet that was printed in advance. */
  const label = await page.evaluate(async () => {
    const token = /XSRF-TOKEN=([^;]+)/.exec(document.cookie)![1];
    const made = await fetch('/api/qr-labels/generated', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', 'X-XSRF-TOKEN': token },
      body: JSON.stringify({ count: 1 }),
    });
    return (await made.json())[0];
  });
  const scanLabel = async () => {
    await page.goto('/storage');
    await page.getByRole('button', { name: 'Scan QR' }).click();
    await page.evaluate(
      (address) => (window as unknown as { hold(a: string): Promise<void> }).hold(address),
      `/api/qr-labels/${label.id}/image.svg`,
    );
  };

  await scanLabel();
  await expect(page.getByText('This label is free.')).toBeVisible();
  await expect(page.locator('cv-qr-lookup .payload')).toHaveText(label.payload);
  await page.getByRole('button', { name: 'Choose the cymbal' }).click();
  await page.getByLabel('Which cymbal gets this label?').fill(line);
  await page.getByRole('button', { name: new RegExp(line) }).click();
  await page.getByRole('button', { name: 'Link and open it' }).click();
  await expect(page).toHaveURL(new RegExp(`${profile}$`));
  const place = page.locator('cv-cymbal-place');
  await expect(place).toContainText('No storage place');

  // Put away, the same label tells the new place.
  await page.goto(profile.replace('/cymbals/', '/storage/place/'));
  const [, drawer, column] = /Drawer (\d), C(\d)/.exec(
    await page.locator('#advice-heading').innerText(),
  )!;
  await page.getByRole('button', { name: "It's there now" }).click();
  await expect(page.getByRole('heading', { name: /^Stored in drawer/ })).toBeVisible();
  await scanLabel();
  await expect(page).toHaveURL(new RegExp(`${profile}$`));
  await expect(place).toContainText(`Flight case ${drawer} · Column C${column}`);

  // Taking it out on the page itself is seen at the top right away.
  await openSection(page, 'Place');
  await page.getByRole('button', { name: 'Take it out' }).click();
  await page.getByRole('button', { name: 'I took it out' }).click();
  await expect(place).toContainText('Taken out for now');
  await expect(place).toContainText(`flight case ${drawer}, column C${column}`);
  expect(complaints).toEqual([]);
});

test('Gear Scout keeps a search for any equipment, and says that eBay is not set up', async ({
  page,
}) => {
  await signIn(page);
  await expect(page.getByRole('heading', { name: 'Your cases' })).toBeVisible();
  await page.goto('/scout?tab=sources');
  const ebay = page.getByRole('region', { name: 'eBay' });
  await expect(ebay).toContainText('Not set up');
  await expect(ebay).toContainText('CYMBAL_EBAY_CLIENT_ID');
  await expect(ebay).toContainText('Sandbox, with test listings only');

  await page.getByRole('button', { name: 'Searches', exact: true }).click();
  await page.getByRole('button', { name: 'New search' }).click();
  await page.getByLabel('Name').fill('A dynamic microphone');
  await page.getByLabel('Kind of equipment').selectOption('MICROPHONES');
  await page.getByLabel('Brand').fill('Shure');
  await page.getByLabel('Model').fill('SM7B');
  await page.getByLabel('Highest price').fill('300');
  await page.getByRole('button', { name: 'Add a source' }).click();
  await page.getByRole('button', { name: 'Save', exact: true }).click();

  const search = page.getByRole('region', { name: 'A dynamic microphone' });
  await expect(search).toContainText('Microphones');
  await expect(search).toContainText('Shure SM7B');
  await expect(search).toContainText('eBay');
  await expect(search).toContainText('Source not set up');
  await expect(search.getByRole('button', { name: 'Run now' })).toBeDisabled();
  await expect(search).toContainText('Model: Approximated');

  await page.setViewportSize({ width: 360, height: 740 });
  await expect(search.getByRole('button', { name: 'Pause' })).toBeVisible();
  await page.getByRole('button', { name: 'Finds', exact: true }).click();
  await expect(page.getByText('Nothing here yet.')).toBeVisible();
  expect(complaints).toEqual([]);
});

test('a visitor makes a client account, which never sees the private area', async ({ page }) => {
  const email = `client-${Date.now()}@example.com`;
  await page.goto('/catalogo');
  await page.getByRole('link', { name: 'Sign in' }).click();
  await page.getByRole('link', { name: 'Create an account' }).click();
  await page.getByLabel('Your name').fill('Ana Client');
  await page.getByLabel('Email').fill(email);
  await page.getByLabel('Password').fill('a long enough secret');
  await page.getByRole('button', { name: 'Create an account' }).click();
  await expect(page).toHaveURL('/catalogo');
  await expect(page.getByRole('link', { name: 'My account' })).toHaveText('Ana Client');

  await page.goto('/collection');
  await expect(page).toHaveURL('/catalogo');
  expect((await page.request.get('/api/cymbals')).status()).toBe(403);

  await page.getByRole('link', { name: 'My account' }).click();
  await expect(page.getByText(email)).toBeVisible();
  await expect(page.getByText('Not confirmed yet')).toBeVisible();
  await page.getByRole('button', { name: 'Sign out' }).click();
  await expect(page).toHaveURL('/catalogo');
  await expect(page.getByRole('link', { name: 'Sign in' })).toBeVisible();
});

test('a cymbal is paid on the page of Stripe, sold, and marked as shipped', async ({ page }) => {
  await signIn(page, '/collection');
  await expect(page.getByRole('heading', { name: 'Collection', exact: true })).toBeVisible();
  // One of those that were scanned and put away before.
  const shown = await (await page.request.get('/api/showroom/cymbals')).json();
  const { id } = shown.find(
    (each: { availability: string; price: { amount: number } | null }) =>
      each.availability === 'IN_COLLECTION_NOT_FOR_SALE' && each.price?.amount === 2000,
  );
  await page.goto(`/cymbals/${id}`);
  await page.getByRole('button', { name: 'Put up for sale' }).click();
  await expect(page).toHaveURL(/\/sales\/[0-9a-f-]+$/);
  await page.locator('#listing-price').fill('2100');
  await page.locator('#listing-currency').selectOption('MXN');
  await page.locator('#listing-condition').selectOption({ label: 'Used, good' });
  await page.getByRole('button', { name: 'Approve for export' }).click();
  await expect(page.getByRole('link', { name: 'Go to the export' })).toBeVisible();

  await page.goto(`/catalogo/${id}`);
  await page.getByRole('button', { name: 'Add to cart' }).click();
  await page.goto('/catalogo/carrito');
  await expect(page.getByText('You pay now')).toBeVisible();
  await expect(page.locator('.charge')).toContainText('MX$2,100.00');
  await expect(page.getByText(/Shipping is not included/)).toBeVisible();
  await page.getByRole('button', { name: 'Proceed to checkout' }).click();

  // Going back is not paying, and the same payment goes on.
  await expect(page.getByRole('heading', { name: '210000 mxn' })).toBeVisible();
  await page.getByRole('link', { name: 'Back' }).click();
  await expect(page.getByText('These cymbals are reserved for you while you pay.')).toBeVisible();
  await page.getByRole('button', { name: 'Proceed to checkout' }).click();
  await page.getByRole('button', { name: 'Pay' }).click();

  await expect(page).toHaveURL(/\/catalogo\/pedidos\/[0-9a-f-]+$/);
  await expect(page.getByRole('heading', { name: 'Thank you! Your order is paid' })).toBeVisible();
  const order = page.url().split('/').at(-1)!;
  const sold = await (await page.request.get(`/api/showroom/cymbals/${id}`)).json();
  expect(sold.exhibit.availability).toBe('SOLD');
  await page.goto('/catalogo/carrito');
  await expect(page.getByText('Your cart is empty.')).toBeVisible();

  await page.goto('/orders');
  await page.locator(`a[href$="${order}"]`).click();
  await page.getByLabel('Carrier').fill('Estafeta');
  await page.getByRole('button', { name: 'Mark as shipped' }).click();
  await expect(page.getByRole('heading', { name: 'Shipped' })).toBeVisible();
  expect(complaints).toEqual([]);
});

// Comes last among the tests that sign in, because it slows signing in down.
test('guessing is slowed down', async ({ page }) => {
  // An address of its own, or the next run would still be locked out.
  await page.setExtraHTTPHeaders({ 'X-Real-IP': `test-${Date.now()}` });
  await page.goto('/login');
  await page.getByLabel('Email').fill('owner');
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

test.describe('for somebody new', () => {
  test.use(NEW_HERE);

  test('starts in Spanish, and the flags switch everything at once', async ({ page }) => {
    await page.goto('/login');
    await expect(page.getByRole('button', { name: 'Entrar' })).toBeVisible();
    await page.getByRole('button', { name: 'English' }).click();
    await expect(page.getByRole('button', { name: 'Sign in' })).toBeVisible();
    await signIn(page);
    await page.getByRole('link', { name: 'Collection', exact: true }).click();
    await page.getByLabel('Search').fill('nothing like this');
    await expect(page.getByText('No cymbals match these filters.')).toBeVisible();

    await page.getByRole('button', { name: 'MXN · Español' }).click();
    await expect(page.getByText('Ningún platillo coincide con estos filtros.')).toBeVisible();
    await expect(page.getByLabel('Buscar')).toHaveValue('nothing like this');
    await expect(page).toHaveTitle('Colección · Fuzz Tienda');

    await page.reload();
    await expect(page.getByRole('heading', { name: 'Colección' })).toBeVisible();
    await expect(page.locator('html')).toHaveAttribute('lang', 'es');
  });
});
