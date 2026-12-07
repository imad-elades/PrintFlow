const { withAndroidManifest } = require('expo/config-plugins');

/**
 * Enables Android cleartext HTTP traffic only for local LAN/dev HTTP builds
 * (when EXPO_PUBLIC_ALLOW_CLEARTEXT=true or an http:// API/Keycloak URL is set without disallowing cleartext).
 */
module.exports = function withCleartextHttp(config) {
  return withAndroidManifest(config, mod => {
    const allowFlag = String(process.env.EXPO_PUBLIC_ALLOW_CLEARTEXT ?? '').toLowerCase();
    const apiUrl = String(process.env.EXPO_PUBLIC_API_URL ?? '');
    const kcUrl = String(process.env.EXPO_PUBLIC_KEYCLOAK_URL ?? '');
    const enable = allowFlag === 'true' || (allowFlag !== 'false' && (apiUrl.startsWith('http://') || kcUrl.startsWith('http://')));
    const app = mod.modResults.manifest.application?.[0];
    if (app && enable) {
      app.$['android:usesCleartextTraffic'] = 'true';
    }
    return mod;
  });
};
