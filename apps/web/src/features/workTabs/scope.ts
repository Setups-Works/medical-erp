"use client";

import { createContext, useContext, useEffect } from "react";
import type { TabReport } from "./model";

/** The tab a screen is in. Outside one (a list, a dashboard) there is nothing to report to and the screen is always in front. */
export const TabScope = createContext<{ id: string; active: boolean; report: (id: string, report: TabReport) => void } | null>(null);

/** False while the screen waits in a tab behind another: it must leave the keys, the pole display and the cursor alone. */
export const useTabInFront = () => useContext(TabScope)?.active ?? true;

/** Tells the tab who the document is for and whether closing it would lose something. */
export function useTabReport({ name, dirty, warning }: TabReport) {
  const scope = useContext(TabScope);
  const id = scope?.id;
  const report = scope?.report;
  useEffect(() => {
    if (id) report?.(id, { name: name || undefined, dirty, warning });
  }, [id, report, name, dirty, warning]);
  // The form is gone while its tab is not: it was saved and shows its result.
  useEffect(() => () => void (id && report?.(id, { dirty: false })), [id, report]);
}
