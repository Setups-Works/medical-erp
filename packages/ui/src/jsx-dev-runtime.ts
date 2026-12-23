import * as react from "react/jsx-dev-runtime";
import { translateProps } from "./i18n/translate";

/** The development twin of jsx-runtime.ts. */
export { Fragment } from "react/jsx-dev-runtime";
export type { JSX } from "react/jsx-dev-runtime";

export const jsxDEV: typeof react.jsxDEV = (type, props, key, isStatic, source, self) => react.jsxDEV(type, translateProps(type, props), key, isStatic, source, self);
