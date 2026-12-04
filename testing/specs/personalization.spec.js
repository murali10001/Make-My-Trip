const assert = require('assert');
const { FRONTEND_URL, openBrowser } = require('../helpers/browser');

async function testPersonalizationAndHome() {
  console.log('Running Personalization & Homepage UI Tests...\n');
  const browser = await openBrowser();
  const page = await browser.newPage({ viewport: { width: 1366, height: 768 } });

  try {
    // Step 1: Open homepage
    await page.goto(FRONTEND_URL, { waitUntil: 'domcontentloaded', timeout: 30000 });
    await page.waitForTimeout(2000);

    const flightsVisible = await page.locator('text=Flights').first().isVisible();
    assert.strictEqual(flightsVisible, true, 'Flights tab should be visible on homepage');
    console.log('PASS: Homepage loaded with Flights section');

    // Step 2: Open profile page without crashing
    await page.goto(`${FRONTEND_URL}/profile`, { waitUntil: 'domcontentloaded', timeout: 30000 });
    await page.waitForTimeout(1500);

    const hasErrorPopup = await page.locator('nextjs-portal').count();
    assert.strictEqual(hasErrorPopup, 0, 'Profile page should not show Next.js error overlay');
    console.log('PASS: Profile page loaded cleanly');
  } finally {
    await browser.close();
  }
}

testPersonalizationAndHome().catch((err) => {
  console.error('FAIL:', err.message);
  process.exit(1);
});
