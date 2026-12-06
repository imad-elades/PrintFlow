import { defineConfig } from '@playwright/test';
import fs from 'node:fs';

const winChrome = 'C:/Program Files/Google/Chrome/Application/chrome.exe';
const launchOptions = fs.existsSync(winChrome) ? { executablePath: winChrome } : {};

export default defineConfig({
  testDir: './e2e',
  timeout: 45_000,
  use: {
    baseURL: process.env.GATEWAY_URL || 'http://localhost:8080',
    headless: true,
    launchOptions,
    viewport: { width: 1280, height: 800 },
  },
});
