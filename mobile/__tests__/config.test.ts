import { API_URL, CLIENT_ID, DEV_PASSWORD_LOGIN, KEYCLOAK, WEB_URL } from '../src/config';

describe('mobile config defaults', () => {
  test('exports expected client id and normalized URLs without trailing slashes', () => {
    expect(CLIENT_ID).toBe('printflow-mobile');
    expect(typeof DEV_PASSWORD_LOGIN).toBe('boolean');
    expect(API_URL).toMatch(/^https?:\/\/.+[^/]$/);
    expect(KEYCLOAK).toMatch(/^https?:\/\/.+\/realms\/PRINTFLOW$/);
    expect(WEB_URL).toMatch(/^https?:\/\/.+[^/]$/);
  });
});
