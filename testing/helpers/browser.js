const fs = require('fs');
const path = require('path');
const { chromium } = require(path.join(__dirname, '../../makemytour/node_modules/playwright'));

const FRONTEND_URL = process.env.FRONTEND_URL || 'http://localhost:3000';
const BACKEND_URL = process.env.BACKEND_URL || 'http://localhost:8081';

async function openBrowser() {
  const chromePath = 'C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe';
  const launchOptions = { headless: true };

  if (fs.existsSync(chromePath)) {
    launchOptions.executablePath = chromePath;
  }

  return chromium.launch(launchOptions);
}

module.exports = {
  FRONTEND_URL,
  BACKEND_URL,
  openBrowser,
};
