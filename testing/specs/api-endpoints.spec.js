const assert = require('assert');
const { BACKEND_URL } = require('../helpers/browser');

async function testApiEndpoints() {
  console.log('Running API Endpoint Tests...\n');
  let passed = 0;
  let failed = 0;

  async function runCheck(testName, fn) {
    try {
      await fn();
      passed++;
      console.log('PASS:', testName);
    } catch (err) {
      failed++;
      console.log('FAIL:', testName, '-', err.message);
    }
  }

  await runCheck('Get all flight statuses', async () => {
    const res = await fetch(`${BACKEND_URL}/api/flights/status`);
    assert.strictEqual(res.status, 200);
    const data = await res.json();
    assert.ok(data.length > 0, 'Expected at least 1 flight status');
  });

  await runCheck('Unknown flight status returns 404', async () => {
    const res = await fetch(`${BACKEND_URL}/api/flight-status/UNKNOWN-999`);
    assert.strictEqual(res.status, 404);
  });

  await runCheck('Get offers has NEWUSER and no duplicate HOTELSPL', async () => {
    const res = await fetch(`${BACKEND_URL}/api/pricing/offers`);
    assert.strictEqual(res.status, 200);
    const offers = await res.json();

    const hasNewUser = offers.some((o) => o.code === 'NEWUSER');
    const hotelSplCount = offers.filter((o) => o.code === 'HOTELSPL').length;

    assert.ok(hasNewUser, 'NEWUSER coupon should exist');
    assert.strictEqual(hotelSplCount, 1, 'HOTELSPL should appear only once');
  });

  await runCheck('Invalid coupon returns 400 Bad Request', async () => {
    const res = await fetch(`${BACKEND_URL}/api/pricing/apply-coupon`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ code: 'INVALID99', amount: 5000 }),
    });
    assert.strictEqual(res.status, 400);
  });

  await runCheck('Signup new user and save preferences', async () => {
    const randomNum = Math.floor(1000 + Math.random() * 9000);
    const email = `student.test.${randomNum}@test.com`;

    const signupRes = await fetch(`${BACKEND_URL}/api/users/signup`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        firstName: 'Test',
        lastName: 'Student',
        email: email,
        phoneNumber: '9876543210',
        password: 'password123',
      }),
    });
    assert.strictEqual(signupRes.status, 201);
    const user = await signupRes.json();

    const wrongLoginRes = await fetch(
      `${BACKEND_URL}/api/users/login?email=${encodeURIComponent(email)}&password=wrongpassword`,
      { method: 'POST' }
    );
    assert.strictEqual(wrongLoginRes.status, 401);

    const prefRes = await fetch(`${BACKEND_URL}/api/selections/preferences`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        userId: user.id,
        userEmail: email,
        preferredSeatType: 'Window / Extra Legroom',
        preferredSeatNo: '1F',
        preferredRoomType: 'Ocean View Premium Suite',
        preferredBedType: 'Super King Suite Bed',
        preferredFloorView: 'High Floor Ocean View',
      }),
    });
    assert.strictEqual(prefRes.status, 201);

    const getPrefRes = await fetch(`${BACKEND_URL}/api/selections/preferences/${user.id}`);
    assert.strictEqual(getPrefRes.status, 200);
    const savedPref = await getPrefRes.json();
    assert.strictEqual(savedPref.preferredSeatNo, '1F');
  });

  await runCheck('Review rating above 5 is rejected (400 or 403)', async () => {
    const res = await fetch(`${BACKEND_URL}/api/reviews`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        targetId: 'ht-101',
        targetType: 'HOTEL',
        rating: 6,
        title: 'Bad rating',
        comment: 'Should fail validation',
      }),
    });
    assert.ok(res.status === 400 || res.status === 403, `Expected 400 or 403, got ${res.status}`);
  });

  await runCheck('Get flights and hotels return 200', async () => {
    const flightsRes = await fetch(`${BACKEND_URL}/api/flights`);
    const hotelsRes = await fetch(`${BACKEND_URL}/api/hotels`);
    assert.strictEqual(flightsRes.status, 200);
    assert.strictEqual(hotelsRes.status, 200);
  });

  console.log(`\nAPI Tests Done: ${passed} passed, ${failed} failed`);
  if (failed > 0) {
    process.exit(1);
  }
}

testApiEndpoints();
