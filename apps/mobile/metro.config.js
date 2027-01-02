const { getSentryExpoConfig } = require("@sentry/react-native/metro");

// Expo's own settings, plus an id in each bundle that lets a crash report find its source map.
module.exports = getSentryExpoConfig(__dirname);
