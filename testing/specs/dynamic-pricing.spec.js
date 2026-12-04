const assert = require('assert');
const { FRONTEND_URL, openBrowser } = require('../helpers/browser');

async function testDynamicPricing() {
  console.log('Running Dynamic Pricing UI Tests...\n');
  const browser = await openBrowser();
  const page = await browser.newPage({ viewport: { width: 1366, height: 768 } });

  try {
    await page.goto(`${FRONTEND_URL}/dynamic-pricing`, { waitUntil: 'domcontentloaded', timeout: 30000 });
    await page.waitForSelector('text=E-Cart Offers & Coupons', { timeout: 15000 });
    await page.waitForTimeout(1500);

    // Check Staycation Club appears only once and NEWUSER is visible
    const staycationCount = await page.locator('text=Staycation Club').count();
    assert.strictEqual(staycationCount, 1, 'Staycation Club deal should appear once');

    const newUserVisible = await page.locator('text=NEWUSER').first().isVisible();
    assert.strictEqual(newUserVisible, true, 'NEWUSER deal should be visible');
    console.log('PASS: Dynamic pricing deals loaded without duplicates');

    // Apply NEWUSER using button
    await page.locator('.bg-slate-50:has-text("NEWUSER") button:has-text("Apply Deal")').click();
    await page.waitForSelector('text=Code \'NEWUSER\' Applied!', { timeout: 10000 });
    console.log('PASS: NEWUSER deal applied');

    // Test lowercase manual coupon code
    const couponInput = page.locator('input[placeholder*="HDFC10"]');
    await couponInput.fill('sbisave');
    await page.locator('button:has-text("Apply"):not(:has-text("Deal"))').click();
    await page.waitForSelector('text=Code \'SBISAVE\' Applied!', { timeout: 10000 });
    console.log('PASS: Lowercase coupon sbisave applied successfully');
  } finally {
    await browser.close();
  }
}

testDynamicPricing().catch((err) => {
  console.error('FAIL:', err.message);
  process.exit(1);
});
