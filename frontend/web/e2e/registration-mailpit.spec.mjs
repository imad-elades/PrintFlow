import { expect, test } from '@playwright/test';
import fs from 'node:fs';
import path from 'node:path';

function readEnv(key, fallback = '') {
  if (process.env[key]) return process.env[key];
  const envFile = path.resolve(process.cwd(), '../../.env');
  if (fs.existsSync(envFile)) {
    const m = fs.readFileSync(envFile, 'utf8').match(new RegExp(`^${key}=(.+)$`, 'm'));
    if (m) return m[1].trim();
  }
  return fallback;
}

const MAILPIT = process.env.MAILPIT_URL || 'http://localhost:8025';
const KC = process.env.KEYCLOAK_URL || 'http://localhost:9080';

async function deleteKeycloakUserByEmail(email) {
  const admin = readEnv('KC_ADMIN');
  const pwd = readEnv('KC_ADMIN_PASSWORD');
  if (!admin || !pwd) return;
  try {
    const tokRes = await fetch(`${KC}/realms/master/protocol/openid-connect/token`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
      body: new URLSearchParams({ grant_type: 'password', client_id: 'admin-cli', username: admin, password: pwd }),
    });
    if (!tokRes.ok) return;
    const { access_token: tok } = await tokRes.json();
    const uRes = await fetch(`${KC}/admin/realms/PRINTFLOW/users?email=${encodeURIComponent(email)}`, {
      headers: { Authorization: `Bearer ${tok}` },
    });
    if (!uRes.ok) return;
    const users = await uRes.json();
    for (const u of users) {
      await fetch(`${KC}/admin/realms/PRINTFLOW/users/${u.id}`, {
        method: 'DELETE',
        headers: { Authorization: `Bearer ${tok}` },
      });
    }
  } catch {
    // best-effort cleanup
  }
}

test('registers new customer, receives verification email in Mailpit, verifies email, and logs in', async ({ page }) => {
  const mailpitCheck = await fetch(`${MAILPIT}/api/v1/messages?limit=1`).catch(() => null);
  expect(mailpitCheck?.ok, `Mailpit must be reachable at ${MAILPIT}`).toBe(true);

  const unique = Date.now();
  const testEmail = `e2e.reg.${unique}@printflow.test`;
  const testPassword = `PrintFlow-E2E-${String(unique).slice(-4)}!`;
  const captureDir = process.env.CAPTURE_DIR || '';

  try {
    // 1. Register via Angular /inscription page
    await page.goto('/inscription', { waitUntil: 'networkidle' });
    await page.fill('#fn', 'Imad');
    await page.fill('#ln', 'TestReg');
    await page.fill('#em', testEmail);
    await page.fill('#pw', testPassword);
    await page.fill('#pw2', testPassword);
    await page.locator('input[name="terms"]').check();
    await page.click('button[type="submit"]');

    await expect(page.locator('h1.t')).toHaveText('Vérifiez votre boîte mail', { timeout: 15_000 });

    // 2. Poll Mailpit API for the verification email
    let msgSummary = null;
    for (let i = 0; i < 30; i++) {
      const listRes = await fetch(`${MAILPIT}/api/v1/messages?limit=25`);
      const listJson = await listRes.json();
      msgSummary = (listJson.messages || []).find(m =>
        (m.To || []).some(t => (t.Address || '').toLowerCase() === testEmail),
      );
      if (msgSummary) break;
      await page.waitForTimeout(500);
    }
    expect(msgSummary, `Expected verification email in Mailpit for ${testEmail}`).toBeTruthy();

    const fullRes = await fetch(`${MAILPIT}/api/v1/message/${msgSummary.ID}`);
    expect(fullRes.ok).toBe(true);
    const fullMsg = await fullRes.json();
    const content = `${fullMsg.Text || ''}\n${fullMsg.HTML || ''}`;
    const match = content.match(/https?:\/\/[^\s"'<>]*\/realms\/PRINTFLOW\/[^\s"'<>]+/i);
    expect(match, `Expected Keycloak action link in email body:\n${content.slice(0, 600)}`).toBeTruthy();
    const verifyUrl = match[0].replace(/&amp;/g, '&');

    if (captureDir) {
      await page.goto(MAILPIT, { waitUntil: 'networkidle' });
      await page.waitForTimeout(500);
      await page.screenshot({ path: path.join(captureDir, 'after_mailpit_inbox.png'), fullPage: true });
    }

    // 3. Follow the verification link in Chrome
    await page.goto(verifyUrl, { waitUntil: 'networkidle' });
    const confirmLink = page.locator('a:has-text("Cliquez ici"), a:has-text("Click here"), input[type="submit"], button[type="submit"]');
    if ((await confirmLink.count()) > 0 && !page.url().startsWith('http://localhost:8080')) {
      await confirmLink.first().click();
      await page.waitForLoadState('networkidle');
    }

    // Wait for redirect back to /login (which then redirects to Keycloak OIDC login) or navigate to /login
    if (page.url().startsWith(KC) && !page.url().includes('/openid-connect/auth')) {
      const backLink = page.locator('a[href*="localhost:8080"], a:has-text("Retour"), a:has-text("Back")');
      if ((await backLink.count()) > 0) {
        await backLink.first().click();
      } else {
        await page.goto('/login', { waitUntil: 'domcontentloaded' });
      }
    }

    // 4. Sign in on Keycloak OIDC page with the newly verified account
    await page.waitForSelector('#username', { timeout: 15_000 });
    await page.fill('#username', testEmail);
    await page.fill('#password', testPassword);
    await page.click('#kc-login');

    await page.waitForURL(u => u.origin === 'http://localhost:8080' && !u.pathname.startsWith('/login'), { timeout: 15_000 });
    await page.waitForLoadState('networkidle');
    await expect(page.getByRole('button', { name: 'Déconnexion' })).toBeVisible({ timeout: 15_000 });

    if (captureDir) {
      await page.screenshot({ path: path.join(captureDir, 'after_registered_login.png'), fullPage: true });
    }
  } finally {
    await deleteKeycloakUserByEmail(testEmail);
  }
});
