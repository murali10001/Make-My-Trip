const assert = require('assert');
const { FRONTEND_URL, openBrowser } = require('../helpers/browser');

async function testBookingCoupons() {
  console.log('Running Booking Coupons UI Tests...\n');
  const browser = await openBrowser();
  const page = await browser.newPage({ viewport: { width: 1366, height: 768 } });

  try {
    // Part 1: Flight Booking Page
    await page.goto(`${FRONTEND_URL}/book-flight/fl-107`, { waitUntil: 'domcontentloaded', timeout: 30000 });
    await page.waitForSelector('text=Fare Summary', { timeout: 15000 });
    await page.waitForTimeout(1500);

    const flightBodyText = await page.locator('body').innerText();
    assert.ok(flightBodyText.includes('NEWUSER'), 'NEWUSER coupon should be shown on flight booking');

    // Check Staycation Club is not duplicated
    const staycationCountFlight = await page.locator('text=Staycation Club').count();
    assert.strictEqual(staycationCountFlight, 1, 'Staycation Club should appear only once');
    console.log('PASS: Flight booking shows unique offers and NEWUSER coupon');

    // Click Apply on NEWUSER
    await page.locator('.bg-white.p-2\\.5:has-text("NEWUSER") button:has-text("Apply")').click();
    await page.waitForSelector('.bg-emerald-100', { timeout: 10000 });
    const flightAppliedText = await page.locator('.bg-emerald-100').innerText();
    assert.ok(flightAppliedText.includes('NEWUSER'));
    console.log('PASS: NEWUSER coupon applied on flight booking');

    // Part 2: Hotel Booking Page
    await page.goto(`${FRONTEND_URL}/book-hotel/ht-2`, { waitUntil: 'domcontentloaded', timeout: 30000 });
    await page.waitForSelector('text=Booking Rate Summary', { timeout: 15000 });
    await page.waitForTimeout(1500);

    const staycationCountHotel = await page.locator('text=Staycation Club').count();
    assert.strictEqual(staycationCountHotel, 1, 'Staycation Club should appear only once on hotel booking');

    await page.locator('.bg-white.p-2\\.5:has-text("NEWUSER") button:has-text("Apply")').click();
    await page.waitForSelector('.bg-emerald-100', { timeout: 10000 });
    const hotelAppliedText = await page.locator('.bg-emerald-100').innerText();
    assert.ok(hotelAppliedText.includes('NEWUSER'));
    console.log('PASS: NEWUSER coupon applied on hotel booking');
  } finally {
    await browser.close();
  }
}

testBookingCoupons().catch((err) => {
  console.error('FAIL:', err.message);
  process.exit(1);
});
