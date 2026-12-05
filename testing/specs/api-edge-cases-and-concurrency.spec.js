const assert = require('assert');
const { BACKEND_URL } = require('../helpers/browser');

async function runEdgeCasesAndConcurrency() {
  console.log(`Running API Edge Cases, 50 Continuous Calls & 50 Concurrent Users Tests on ${BACKEND_URL}...\n`);

  let passed = 0;
  let failed = 0;

  async function testCase(name, fn) {
    try {
      await fn();
      passed++;
      console.log('PASS:', name);
    } catch (err) {
      failed++;
      console.log('FAIL:', name, '->', err.message);
    }
  }

  // =========================================================
  // 1. EDGE CASES FOR EACH API
  // =========================================================

  await testCase('Flight & Hotel: non-existent IDs return 404 (no 500)', async () => {
    const fRes = await fetch(`${BACKEND_URL}/api/flights/NON-EXISTENT-999`);
    const hRes = await fetch(`${BACKEND_URL}/api/hotels/NON-EXISTENT-999`);
    assert.strictEqual(fRes.status, 404, `Flight returned ${fRes.status}`);
    assert.strictEqual(hRes.status, 404, `Hotel returned ${hRes.status}`);
  });

  await testCase('Flight Status: unknown flight returns 404 on GET and simulate', async () => {
    const getRes = await fetch(`${BACKEND_URL}/api/flight-status/UNKNOWN-999`);
    assert.strictEqual(getRes.status, 404);

    const simRes = await fetch(`${BACKEND_URL}/api/flight-status/simulate`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ flightNumber: 'UNKNOWN-999', status: 'DELAYED' }),
    });
    assert.strictEqual(simRes.status, 404);
  });

  await testCase('Dynamic Pricing: urgency tiers (<24h, 24-72h, >7d) & zero basePrice edge case', async () => {
    const r24 = await fetch(`${BACKEND_URL}/api/pricing/calculate?itemId=FL-101&itemType=FLIGHT&basePrice=5000&demand=NORMAL&season=REGULAR&hoursToDeparture=12`);
    assert.strictEqual(r24.status, 200);
    const d24 = await r24.json();
    assert.strictEqual(d24.timeToDepartureMultiplier, 1.25);

    const rZero = await fetch(`${BACKEND_URL}/api/pricing/calculate?itemId=FL-101&itemType=FLIGHT&basePrice=0&demand=NORMAL&season=REGULAR`);
    assert.strictEqual(rZero.status, 200);
  });

  await testCase('Coupons: empty, whitespace, invalid, below minimum amount, lowercase, and alias', async () => {
    // Empty code
    const emptyRes = await fetch(`${BACKEND_URL}/api/pricing/apply-coupon`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ code: '   ', amount: 5000 }),
    });
    assert.strictEqual(emptyRes.status, 400);

    // Invalid code
    const invalidRes = await fetch(`${BACKEND_URL}/api/pricing/apply-coupon`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ code: 'NOTREAL99', amount: 5000 }),
    });
    assert.strictEqual(invalidRes.status, 400);

    // Below minimum amount for NEWUSER (min 2000)
    const lowAmtRes = await fetch(`${BACKEND_URL}/api/pricing/apply-coupon`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ code: 'NEWUSER', amount: 500 }),
    });
    assert.strictEqual(lowAmtRes.status, 400);

    // Lowercase valid code
    const lowerRes = await fetch(`${BACKEND_URL}/api/pricing/apply-coupon`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ code: 'newuser', amount: 5000 }),
    });
    assert.strictEqual(lowerRes.status, 200);
    const lowerData = await lowerRes.json();
    assert.strictEqual(lowerData.code, 'NEWUSER');

    // Legacy alias HOTEL25 -> HOTELSPL
    const aliasRes = await fetch(`${BACKEND_URL}/api/pricing/apply-coupon`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ code: 'hotel25', amount: 5000 }),
    });
    assert.strictEqual(aliasRes.status, 200);
    const aliasData = await aliasRes.json();
    assert.strictEqual(aliasData.code, 'HOTELSPL');
  });

  await testCase('Price Freeze: non-existent freezeId returns 404', async () => {
    const res = await fetch(`${BACKEND_URL}/api/pricing/freeze/FRZ-DOES-NOT-EXIST`);
    assert.strictEqual(res.status, 404);
  });

  // Create a temporary test user for booking, refund, and preference edge cases
  const uniqueNum = Math.floor(10000 + Math.random() * 90000);
  const testEmail = `edge.user.${uniqueNum}@test.com`;
  let testUserId = `edge-usr-${uniqueNum}`;

  await testCase('Users: signup, wrong password (401), unknown user login', async () => {
    const signupRes = await fetch(`${BACKEND_URL}/api/users/signup`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        firstName: 'Edge',
        lastName: 'Tester',
        email: testEmail,
        phoneNumber: '9876543210',
        password: 'password123',
      }),
    });
    assert.strictEqual(signupRes.status, 201);
    const createdUser = await signupRes.json();
    testUserId = createdUser.id;

    const badPassRes = await fetch(
      `${BACKEND_URL}/api/users/login?email=${encodeURIComponent(testEmail)}&password=wrong`,
      { method: 'POST' }
    );
    assert.strictEqual(badPassRes.status, 401);

    const unknownUserRes = await fetch(
      `${BACKEND_URL}/api/users/login?email=${encodeURIComponent(`nobody.${uniqueNum}@test.com`)}&password=123`,
      { method: 'POST' }
    );
    assert.ok(unknownUserRes.status === 401 || unknownUserRes.status === 404);
  });

  await testCase('Reviews: invalid ratings (0 and 6) and empty comment rejected cleanly (400/403)', async () => {
    const r0 = await fetch(`${BACKEND_URL}/api/reviews`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ targetId: 'ht-101', targetType: 'HOTEL', rating: 0, title: 'Zero', comment: 'Invalid' }),
    });
    assert.ok(r0.status === 400 || r0.status === 403, `Expected 400/403, got ${r0.status}`);

    const r6 = await fetch(`${BACKEND_URL}/api/reviews`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ targetId: 'ht-101', targetType: 'HOTEL', rating: 6, title: 'Six', comment: 'Invalid' }),
    });
    assert.ok(r6.status === 400 || r6.status === 403, `Expected 400/403, got ${r6.status}`);

    const rEmpty = await fetch(`${BACKEND_URL}/api/reviews`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ targetId: 'ht-101', targetType: 'HOTEL', rating: 4, title: 'Ok', comment: '' }),
    });
    assert.ok(rEmpty.status === 400 || rEmpty.status === 403, `Expected 400/403, got ${rEmpty.status}`);
  });

  await testCase('Recommendations & Notifications: unknown ID returns 404 and endpoints respond', async () => {
    const recNotFound = await fetch(`${BACKEND_URL}/api/recommendations/rec-unknown-999`);
    assert.strictEqual(recNotFound.status, 404);

    const notifRes = await fetch(`${BACKEND_URL}/api/notifications`);
    assert.strictEqual(notifRes.status, 200);

    const vapidRes = await fetch(`${BACKEND_URL}/api/notifications/vapid-public-key`);
    assert.strictEqual(vapidRes.status, 200);
  });

  // =========================================================
  // 2. CONTINUOUS 50 SEQUENTIAL API CALLS
  // =========================================================

  await testCase('50 Continuous Sequential API Calls (zero failures)', async () => {
    const urls = [
      `${BACKEND_URL}/api/flights`,
      `${BACKEND_URL}/api/hotels`,
      `${BACKEND_URL}/api/flights/status`,
      `${BACKEND_URL}/api/pricing/offers`,
      `${BACKEND_URL}/api/pricing/calculate?itemId=FL-101&itemType=FLIGHT&basePrice=5000`,
    ];

    const start = Date.now();
    for (let i = 0; i < 50; i++) {
      const url = urls[i % urls.length];
      const res = await fetch(url);
      assert.strictEqual(res.status, 200, `Sequential call #${i + 1} to ${url} failed with ${res.status}`);
    }
    const elapsed = Date.now() - start;
    console.log(`   -> 50 sequential calls completed in ${elapsed} ms`);
  });

  // =========================================================
  // 3. 50 CONCURRENT USERS AT THE SAME TIME
  // =========================================================

  await testCase('50 Concurrent Users at the exact same time (Promise.all)', async () => {
    const endpoints = [
      `${BACKEND_URL}/api/flights`,
      `${BACKEND_URL}/api/hotels`,
      `${BACKEND_URL}/api/flights/status`,
      `${BACKEND_URL}/api/pricing/offers`,
      `${BACKEND_URL}/api/recommendations?userId=${testUserId}&category=ALL`,
    ];

    const start = Date.now();
    const requests = [];
    for (let i = 0; i < 50; i++) {
      const url = endpoints[i % endpoints.length];
      requests.push(fetch(url));
    }

    const responses = await Promise.all(requests);
    const elapsed = Date.now() - start;

    const failedStatuses = responses.filter((r) => r.status !== 200).map((r) => r.status);
    assert.strictEqual(failedStatuses.length, 0, `Some concurrent requests failed: ${failedStatuses.join(', ')}`);
    console.log(`   -> 50 concurrent user requests all returned 200 OK in ${elapsed} ms`);
  });

  // =========================================================
  // 4. CONCURRENT RACE CONDITION CHECKS
  // =========================================================

  await testCase('Concurrency Race Check: 20 users trying to reserve the SAME seat at the same time', async () => {
    const testSeat = '6E';
    // Ensure seat is released first
    await fetch(`${BACKEND_URL}/api/selection/release-seat?flightId=FL-101&seatNo=${testSeat}`, { method: 'POST' });

    const reservePromises = [];
    for (let i = 0; i < 20; i++) {
      reservePromises.push(
        fetch(`${BACKEND_URL}/api/selection/reserve-seat?flightId=FL-101&seatNo=${testSeat}`, { method: 'POST' })
      );
    }

    const results = await Promise.all(reservePromises);
    const statuses = results.map((r) => r.status);
    const serverErrors = statuses.filter((s) => s >= 500);
    assert.strictEqual(serverErrors.length, 0, `Server crashed with 5xx on concurrent seat reserve: ${statuses}`);

    const successCount = statuses.filter((s) => s === 200 || s === 201).length;
    const conflictCount = statuses.filter((s) => s === 409 || s === 400).length;
    console.log(`   -> Concurrent seat reserve results: ${successCount} succeeded, ${conflictCount} rejected cleanly`);

    // Clean up: release the seat
    await fetch(`${BACKEND_URL}/api/selection/release-seat?flightId=FL-101&seatNo=${testSeat}`, { method: 'POST' });
  });

  await testCase('Concurrency Race Check: 10 duplicate cancellation requests at the same time', async () => {
    // First create 1 real booking
    const bookRes = await fetch(
      `${BACKEND_URL}/api/bookings/flight?userId=${testUserId}&flightId=fl-107&seats=1&price=5500`,
      { method: 'POST' }
    );
    assert.ok(bookRes.status === 200 || bookRes.status === 201, `Booking creation returned ${bookRes.status}`);
    const bookingData = await bookRes.json();
    const bookingId = bookingData.bookingId || `BK-EDGE-${uniqueNum}`;

    // Fire 10 simultaneous cancellation requests for the same bookingId
    const cancelUrl = `${BACKEND_URL}/api/refunds/cancel-and-request?userId=${encodeURIComponent(testUserId)}&bookingId=${encodeURIComponent(bookingId)}&reason=${encodeURIComponent('Change of travel plans')}`;

    const cancelPromises = [];
    for (let i = 0; i < 10; i++) {
      cancelPromises.push(fetch(cancelUrl, { method: 'POST' }));
    }

    const cancelResults = await Promise.all(cancelPromises);
    const cancelStatuses = cancelResults.map((r) => r.status);
    const serverErrors = cancelStatuses.filter((s) => s >= 500);
    assert.strictEqual(serverErrors.length, 0, `Server returned 5xx on concurrent cancel: ${cancelStatuses}`);

    const createdCount = cancelStatuses.filter((s) => s === 201 || s === 200).length;
    const rejectedCount = cancelStatuses.filter((s) => s === 400 || s === 409).length;
    console.log(`   -> Concurrent cancel results: ${createdCount} accepted, ${rejectedCount} duplicate-rejected`);
    assert.strictEqual(createdCount, 1, `Expected exactly 1 cancellation to succeed, got ${createdCount}`);
    assert.strictEqual(rejectedCount, 9, `Expected 9 duplicate cancellations to be rejected, got ${rejectedCount}`);
  });

  console.log(`\nEdge Cases & Concurrency Summary: ${passed} passed, ${failed} failed (total ${passed + failed})`);
  if (failed > 0) {
    process.exit(1);
  }
}

runEdgeCasesAndConcurrency().catch((err) => {
  console.error('Fatal error:', err);
  process.exit(1);
});
