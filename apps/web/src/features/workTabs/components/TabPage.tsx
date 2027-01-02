"use client";

import { usePathname, useSearchParams } from "next/navigation";
import { Suspense, useContext, useLayoutEffect, useRef } from "react";
import { tabHref } from "../model";
import { WorkTabsContext } from "./WorkTabs";

/**
 * Around the screen of a page that opens in a work tab (model.ts TAB_KINDS). The screen itself is drawn by the shell
 * (WorkTabPanes), which keeps it while the person is on another tab or page; outside the shell it is drawn here.
 */
export function TabPage({ children }: { children: React.ReactNode }) {
  if (!useContext(WorkTabsContext)) return <>{children}</>;
  return <Suspense><Visit>{children}</Visit></Suspense>;
}

function Visit({ children }: { children: React.ReactNode }) {
  const { visit, show } = useContext(WorkTabsContext)!;
  const query = useSearchParams().toString();
  const href = tabHref(`${usePathname()}${query ? `?${query}` : ""}`);
  const content = useRef(children);
  // Development runs each effect twice; the second must not count as another visit.
  const visited = useRef("");
  useLayoutEffect(() => {
    if (visited.current === href) return;
    visited.current = href;
    visit(href, content.current);
  }, [href, visit]);
  useLayoutEffect(() => {
    show(true);
    return () => show(false);
  }, [show]);
  return null;
}
