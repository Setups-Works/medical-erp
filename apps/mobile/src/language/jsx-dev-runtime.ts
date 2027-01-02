import { translateProps } from "@marunthagam/ui/i18n";
import * as react from "react/jsx-dev-runtime";

/** The development twin of jsx-runtime.ts. */
export { Fragment } from "react/jsx-dev-runtime";

export const jsxDEV: typeof react.jsxDEV = (type, props, key, isStatic, source, self) => react.jsxDEV(type, translateProps(type, props), key, isStatic, source, self);
