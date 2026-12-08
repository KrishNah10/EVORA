const { withAndroidManifest } = require('expo/config-plugins');

/**
 * Sets android:allowBackup="false" on the Android <application> element so OS
 * cloud backups cannot exfiltrate local offline SQLite user databases (Phase 4
 * SQLite security hardening requirement).
 */
module.exports = function withNoAndroidBackup(config) {
  return withAndroidManifest(config, (modConfig) => {
    const manifest = modConfig.modResults.manifest;
    if (manifest.application && manifest.application.length > 0) {
      manifest.application[0].$['android:allowBackup'] = 'false';
    }
    return modConfig;
  });
};
