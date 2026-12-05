const { spawnSync } = require('child_process');
const path = require('path');

const rootFolder = path.resolve(__dirname, '..');
const mode = process.argv[2] || 'all';

const apiTests = [
  'testing/specs/api-endpoints.spec.js',
  'testing/specs/api-edge-cases-and-concurrency.spec.js',
];

const browserTests = [
  'testing/specs/personalization.spec.js',
  'testing/specs/booking-coupons.spec.js',
  'testing/specs/flight-status.spec.js',
  'testing/specs/dynamic-pricing.spec.js',
];

const loadTests = [
  'testing/load/run_load_test.js',
];

let testsToRun = [];
if (mode === 'api') {
  testsToRun = apiTests;
} else if (mode === 'browser') {
  testsToRun = browserTests;
} else if (mode === 'load') {
  testsToRun = loadTests;
} else if (mode === 'all') {
  testsToRun = [...apiTests, ...browserTests];
} else {
  console.log('Usage: node testing/run_all_tests.js [all|api|browser|load]');
  process.exit(1);
}

console.log(`Starting Playwright + Node.js tests (mode: ${mode})...\n`);

let failedCount = 0;

for (const testFile of testsToRun) {
  console.log(`--- Running ${testFile} ---`);
  const result = spawnSync('node', [testFile], { cwd: rootFolder, stdio: 'inherit' });

  if (result.status !== 0) {
    failedCount++;
    console.log(`FAILED: ${testFile}\n`);
  } else {
    console.log(`PASSED: ${testFile}\n`);
  }
}

console.log(`Done! ${testsToRun.length - failedCount}/${testsToRun.length} test files passed.`);
if (failedCount > 0) {
  process.exit(1);
}
