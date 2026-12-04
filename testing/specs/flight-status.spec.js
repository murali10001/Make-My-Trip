const assert = require('assert');
const { FRONTEND_URL, openBrowser } = require('../helpers/browser');

async function testFlightStatus() {
  console.log('Running Flight Status UI Tests...\n');
  const browser = await openBrowser();
  const context = await browser.newContext({
    viewport: { width: 1366, height: 768 },
    permissions: ['notifications'],
  });
  const page = await context.newPage();

  const errors = [];
  page.on('pageerror', (err) => errors.push(err.message));

  try {
    // Open flight status page
    await page.goto(`${FRONTEND_URL}/flight-status`, { waitUntil: 'domcontentloaded', timeout: 30000 });
    await page.waitForTimeout(2500);

    const hasErrorOverlay = await page.locator('nextjs-portal').count();
    assert.strictEqual(hasErrorOverlay, 0, 'Flight status page should not show runtime error overlay');
    console.log('PASS: Flight status page loaded without runtime errors');

    // Click Simulate Next State button if present
    const simButton = page.locator('button:has-text("Simulate Next State")');
    if (await simButton.count() > 0) {
      await simButton.first().click();
      await page.waitForTimeout(1500);
    }

    const bodyText = await page.locator('body').innerText();
    assert.strictEqual(bodyText.includes('Unhandled Runtime Error'), false, 'No unhandled runtime error after simulation');
    assert.strictEqual(errors.length, 0, 'No uncaught page errors');
    console.log('PASS: Flight status simulation ran cleanly');
  } finally {
    await browser.close();
  }
}

testFlightStatus().catch((err) => {
  console.error('FAIL:', err.message);
  process.exit(1);
});
