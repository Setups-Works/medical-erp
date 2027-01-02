const expo = require.resolve("babel-preset-expo", { paths: [require.resolve("expo/package.json")] });

/** A function, because Metro also asks for these settings without naming a file. */
const isLibrary = (file) => !!file && file.includes("node_modules");

// Our own screens create their elements with src/language/jsx-runtime.ts, which translates them (ADR-0025). Libraries use React's.
module.exports = function (api) {
  api.cache(true);
  return {
    overrides: [
      { test: isLibrary, presets: [expo] },
      { exclude: isLibrary, presets: [[expo, { jsxImportSource: "@/language" }]] },
    ],
  };
};
