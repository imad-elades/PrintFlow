const { withAndroidManifest } = require('expo/config-plugins');

/** Enables Android cleartext HTTP traffic so local LAN / emulator HTTP gateway and Keycloak URLs work in release builds. */
module.exports = function withCleartextHttp(config) {
  return withAndroidManifest(config, mod => {
    const app = mod.modResults.manifest.application?.[0];
    if (app) {
      app.$['android:usesCleartextTraffic'] = 'true';
    }
    return mod;
  });
};
