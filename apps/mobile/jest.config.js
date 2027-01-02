/** @type {import('jest').Config} */
module.exports = {
  preset: "jest-expo",
  setupFiles: ["<rootDir>/tests/support/native.js"],
  moduleNameMapper: {
    "^@/(.*)$": "<rootDir>/src/$1",
    // Jest runs CommonJS; the app itself uses the package's ES modules.
    "^lucide-react-native/icons/(.*)$": "<rootDir>/node_modules/lucide-react-native/dist/cjs/icons/$1.js",
  },
  testMatch: ["<rootDir>/src/**/*.test.ts?(x)", "<rootDir>/tests/**/*.test.{js,ts,tsx}"],
};
