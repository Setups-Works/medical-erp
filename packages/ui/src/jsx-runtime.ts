import * as react from "react/jsx-runtime";
import { translateProps } from "./i18n/translate";

// The web app compiles its JSX against this file (apps/web/tsconfig.json, jsxImportSource), so every screen is translated in
// one place (ADR-0025). A file that prints a legal paper opts out with `/** @jsxImportSource react */` on its first line.
export { Fragment } from "react/jsx-runtime";
export type { JSX } from "react/jsx-runtime";

export const jsx: typeof react.jsx = (type, props, key) => react.jsx(type, translateProps(type, props), key);
export const jsxs: typeof react.jsxs = (type, props, key) => react.jsxs(type, translateProps(type, props), key);
