"use client";

import { AppRouterContext } from "next/dist/shared/lib/app-router-context.shared-runtime";
import { PathnameContext, SearchParamsContext } from "next/dist/shared/lib/hooks-client-context.shared-runtime";
import { useContext, useEffect, useLayoutEffect, useMemo, useRef } from "react";
import { OverlayScope } from "@marunthagam/ui";
import { pathOf, queryOf, type WorkTab } from "../model";
import { TabScope } from "../scope";
import { WorkTabsContext } from "./WorkTabs";

/** Every open tab's screen; only the one in front is shown, the others stay as they were left. */
export function WorkTabPanes() {
  const { panes, activeId } = useContext(WorkTabsContext)!;
  return panes.map((tab) => <Pane key={`${tab.id}:${tab.rev}`} tab={tab} active={tab.id === activeId} />);
}

/**
 * One tab. Its screen reads its own address and gets its own router, so the screens know nothing of tabs: one that saves
 * while another is in front must not take that one off the screen. These contexts are what `next/navigation` reads; they
 * are internal to Next, so check this file when `next` is upgraded.
 */
function Pane({ tab, active }: { tab: WorkTab; active: boolean }) {
  const { report, navigate } = useContext(WorkTabsContext)!;
  const router = useContext(AppRouterContext);
  const { id, href, content } = tab;
  const box = useRef<HTMLDivElement>(null);

  const own = useMemo(() => router && { ...router, push: (...to: Parameters<typeof router.push>) => navigate(id, "push", ...to), replace: (...to: Parameters<typeof router.replace>) => navigate(id, "replace", ...to) }, [router, navigate, id]);
  const query = useMemo(() => new URLSearchParams(queryOf(href)), [href]);
  const scope = useMemo(() => ({ id, active, report }), [id, active, report]);

  // The cursor goes back to where it was.
  const last = useRef<HTMLElement | null>(null);
  useEffect(() => {
    const el = box.current;
    // A field with autoFocus took the cursor before this listened.
    if (el?.contains(document.activeElement)) last.current = document.activeElement as HTMLElement;
    const onFocus = (e: FocusEvent) => {
      last.current = e.target as HTMLElement;
    };
    el?.addEventListener("focusin", onFocus);
    return () => el?.removeEventListener("focusin", onFocus);
  }, []);
  useLayoutEffect(() => {
    if (!active) return;
    const back = () => last.current?.focus({ preventScroll: true });
    back();
    // A dialog of the tab just left holds the cursor until it is gone.
    const timers = [0, 250].map((ms) => setTimeout(() => document.activeElement === document.body && back(), ms));
    return () => timers.forEach(clearTimeout);
  }, [active]);

  return (
    <div ref={box} hidden={!active} className="ledger contents" data-testid="work-tab-pane">
      <AppRouterContext.Provider value={own}>
        <PathnameContext.Provider value={pathOf(href)}>
          <SearchParamsContext.Provider value={query}>
            <OverlayScope.Provider value={active}>
              <TabScope.Provider value={scope}>{content}</TabScope.Provider>
            </OverlayScope.Provider>
          </SearchParamsContext.Provider>
        </PathnameContext.Provider>
      </AppRouterContext.Provider>
    </div>
  );
}
