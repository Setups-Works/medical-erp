import { translateProps } from "@marunthagam/ui/i18n";
import * as react from "react/jsx-runtime";

/** babel.config.js compiles every screen against this file, so all of them are translated in one place, as on the web (ADR-0025). */
export { Fragment } from "react/jsx-runtime";

export const jsx: typeof react.jsx = (type, props, key) => react.jsx(type, translateProps(type, props), key);
export const jsxs: typeof react.jsxs = (type, props, key) => react.jsxs(type, translateProps(type, props), key);
