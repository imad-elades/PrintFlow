import { CLIENT_ID, DEV_PASSWORD_LOGIN, resolveConfig, validateDeviceUrl } from '../src/config';

describe('mobile config env resolution', () => {
  test('accepts LAN IPv4 URLs, strips trailing slashes, and rejects localhost/keycloak', () => {
    const cfg = resolveConfig({
      EXPO_PUBLIC_API_URL: 'http://192.168.1.50:8080/',
      EXPO_PUBLIC_KEYCLOAK_URL: 'http://192.168.1.50:9080/realms/PRINTFLOW/',
      EXPO_PUBLIC_DEV_PASSWORD_LOGIN: 'true',
    });
    expect(cfg.configError).toBeNull();
    expect(cfg.apiUrl).toBe('http://192.168.1.50:8080');
    expect(cfg.keycloakUrl).toBe('http://192.168.1.50:9080/realms/PRINTFLOW');
    expect(cfg.webUrl).toBe('http://192.168.1.50:8080');
    expect(cfg.clientId).toBe('printflow-mobile');
    expect(cfg.devPasswordLogin).toBe(true);
    expect(CLIENT_ID).toBe('printflow-mobile');
    expect(typeof DEV_PASSWORD_LOGIN).toBe('boolean');
  });

  test('never injects hardcoded IPs when env vars are unset', () => {
    const cfg = resolveConfig({});
    expect(cfg.apiUrl).toBe('');
    expect(cfg.keycloakUrl).toBe('');
    expect(cfg.configError).toContain('EXPO_PUBLIC_API_URL');
    expect(cfg.configError).toContain('EXPO_PUBLIC_KEYCLOAK_URL');
  });

  test('rejects localhost, 127.0.0.1, and internal docker keycloak hostname', () => {
    expect(() => validateDeviceUrl('EXPO_PUBLIC_API_URL', 'http://localhost:8080')).toThrow(/localhost/);
    expect(() => validateDeviceUrl('EXPO_PUBLIC_API_URL', 'http://127.0.0.1:8080')).toThrow(/127\.0\.0\.1/);
    expect(() => validateDeviceUrl('EXPO_PUBLIC_KEYCLOAK_URL', 'http://keycloak:8080/realms/PRINTFLOW')).toThrow(/keycloak/);
  });
});
