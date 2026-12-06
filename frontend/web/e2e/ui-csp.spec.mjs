import { expect, test } from '@playwright/test';
import fs from 'node:fs';
import path from 'node:path';

function demoPassword() {
  if (process.env.DEMO_PASSWORD) return process.env.DEMO_PASSWORD;
  const envFile = path.resolve(process.cwd(), '../../.env');
  if (fs.existsSync(envFile)) {
    const m = fs.readFileSync(envFile, 'utf8').match(/^DEMO_PASSWORD=(.+)$/m);
    if (m) return m[1].trim();
  }
  return '';
}

test('loads /, /login and authenticated dashboard without CSP/console errors and applies Auto/Clair/Sombre themes', async ({ page }) => {
  const cspOrConsoleErrors = [];
  const httpErrors = [];

  page.on('console', msg => {
    const txt = msg.text();
    if (msg.type() === 'error' || /Content Security Policy|Refused to/i.test(txt)) {
      cspOrConsoleErrors.push(`[${msg.type()}] ${txt}`);
    }
  });
  page.on('pageerror', err => cspOrConsoleErrors.push(`[pageerror] ${err.message}`));
  page.on('response', res => {
    if (res.status() >= 400) httpErrors.push(`${res.status()} ${res.url()}`);
  });

  // 1. Public landing /
  await page.goto('/', { waitUntil: 'networkidle' });
  const landingStyles = await page.evaluate(() => {
    const links = [...document.querySelectorAll('link[rel=stylesheet]')];
    const cs = getComputedStyle(document.body);
    return {
      medias: links.map(l => l.media),
      bg: cs.backgroundColor,
      font: cs.fontFamily,
    };
  });
  expect(landingStyles.medias.length).toBeGreaterThan(0);
  expect(landingStyles.medias.every(m => m !== 'print')).toBe(true);
  expect(landingStyles.font).toContain('Inter');
  expect(landingStyles.bg).not.toBe('rgba(0, 0, 0, 0)');

  // Theme checks on landing: Clair, Sombre, Auto
  await page.getByRole('button', { name: 'Clair', exact: true }).click();
  await expect(page.locator('html')).toHaveAttribute('data-theme', 'light');
  const lightBg = await page.evaluate(() => getComputedStyle(document.body).backgroundColor);
  expect(lightBg).toBe('rgb(246, 242, 235)');

  await page.getByRole('button', { name: 'Sombre', exact: true }).click();
  await expect(page.locator('html')).toHaveAttribute('data-theme', 'dark');
  const darkBg = await page.evaluate(() => getComputedStyle(document.body).backgroundColor);
  expect(darkBg).toBe('rgb(21, 18, 14)');
  expect(darkBg).not.toBe(lightBg);

  await page.getByRole('button', { name: 'Auto', exact: true }).click();
  expect(await page.locator('html').getAttribute('data-theme')).toBeNull();

  // 2. /login redirects to Keycloak login page with styles applied
  await page.goto('/login', { waitUntil: 'networkidle' });
  await page.waitForURL(/\/realms\/PRINTFLOW\//, { timeout: 15_000 });
  await expect(page.locator('#username')).toBeVisible();
  const kcFont = await page.evaluate(() => getComputedStyle(document.body).fontFamily);
  expect(kcFont).toContain('Inter');

  // 3. Log in -> authenticated Dashboard, /wall, /inspections, /twin
  const pwd = demoPassword();
  test.skip(!pwd, 'DEMO_PASSWORD required for authenticated dashboard Playwright check');

  await page.fill('#username', 'admin');
  await page.fill('#password', pwd);
  await page.click('#kc-login');
  await page.waitForURL(url => url.origin === 'http://localhost:8080', { timeout: 15_000 });
  await page.waitForLoadState('networkidle');
  await page.waitForTimeout(800);

  const dashInfo = await page.evaluate(() => {
    const cs = getComputedStyle(document.body);
    const maxSvgW = Math.max(0, ...[...document.querySelectorAll('svg')].map(s => s.getBoundingClientRect().width));
    return { bg: cs.backgroundColor, font: cs.fontFamily, maxSvgW };
  });
  expect(dashInfo.font).toContain('Inter');
  expect(dashInfo.maxSvgW).toBeLessThan(120);

  // Check Sombre / Clair / Auto inside authenticated app shell
  await page.getByRole('button', { name: 'Sombre', exact: true }).click();
  await expect(page.locator('html')).toHaveAttribute('data-theme', 'dark');
  expect(await page.evaluate(() => getComputedStyle(document.body).backgroundColor)).toBe('rgb(21, 18, 14)');

  await page.getByRole('button', { name: 'Clair', exact: true }).click();
  await expect(page.locator('html')).toHaveAttribute('data-theme', 'light');
  expect(await page.evaluate(() => getComputedStyle(document.body).backgroundColor)).toBe('rgb(246, 242, 235)');

  await page.getByRole('button', { name: 'Auto', exact: true }).click();
  expect(await page.locator('html').getAttribute('data-theme')).toBeNull();

  for (const route of ['/wall', '/inspections', '/twin']) {
    await page.goto(route, { waitUntil: 'networkidle' });
    await page.waitForTimeout(400);
    const { logoW, giantSvgs } = await page.evaluate(() => {
      const logo = document.querySelector('aside.rail svg');
      const giant = [...document.querySelectorAll('svg')].filter(s => {
        const r = s.getBoundingClientRect();
        return r.width > 400 && r.height > 400;
      }).length;
      return { logoW: logo ? logo.getBoundingClientRect().width : 0, giantSvgs: giant };
    });
    expect(logoW).toBeGreaterThan(0);
    expect(logoW).toBeLessThan(40);
    expect(giantSvgs).toBe(0);
  }

  expect(cspOrConsoleErrors).toEqual([]);
  expect(httpErrors).toEqual([]);
});
