"use client";

import { useCallback, useSyncExternalStore } from "react";
import { formatKeys, isMac } from "../keys";

const subscribe = () => () => {};

/** `keys("Ctrl+S")` for this computer. The static pre-render writes the Windows names, then a Mac corrects them. */
export function useKeyText() {
  const mac = useSyncExternalStore(subscribe, isMac, () => false);
  return useCallback((text: string) => formatKeys(text, mac), [mac]);
}
