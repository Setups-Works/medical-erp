"use client";

import { usePathname, useRouter } from "next/navigation";
import { createContext, useCallback, useEffect, useMemo, useReducer, useRef, useState } from "react";
import { toast } from "sonner";
import { ConfirmDialog } from "@marunthagam/ui";
import { shortcutKeys } from "@/config/shortcuts";
import { useShortcut } from "@/hooks/useGoToShortcuts";
import { MAX_TABS, NO_TABS, kindOf, openTabs, pathOf, reduceTabs, tabHref, tabTitle, type TabReport, type WorkTab } from "../model";

type Router = ReturnType<typeof useRouter>;
type Go = Parameters<Router["push"]>;

export type WorkTabsValue = {
  tabs: WorkTab[];
  /** Everything to draw, with the finished ones that wait for the next page. */
  panes: WorkTab[];
  /** The tab on the screen; null on any other page. */
  activeId: string | null;
  visit: (href: string, content: React.ReactNode) => void;
  show: (shown: boolean) => void;
  report: (id: string, report: TabReport) => void;
  activate: (id: string) => void;
  /** Opens another `path` beside what is open. */
  open: (path: string) => void;
  /** Closes the tab, asking first when something would be lost. */
  close: (id: string) => void;
  /** Where a screen in the tab asks to go. */
  navigate: (id: string, how: "push" | "replace", ...to: Go) => void;
};
export const WorkTabsContext = createContext<WorkTabsValue | null>(null);

const SWITCH = "global.switch-to-open";
const here = () => tabHref(`${window.location.pathname}${window.location.search}`);
/** An open menu or option list keeps the keys until it is closed. */
const listOpen = () => document.querySelector("[role=menu], [data-radix-select-viewport]") !== null;

/**
 * Work tabs: several bills, orders and invoices open at once, like the tabs of a browser. Each keeps its own screen with
 * all that was typed; the address bar follows the one in front. They live as long as the signed-in frame: a reload starts
 * again, so the browser asks before one that would lose something.
 */
export function WorkTabsProvider({ children }: { children: React.ReactNode }) {
  const router = useRouter();
  const pathname = usePathname();
  const [state, dispatch] = useReducer(reduceTabs, NO_TABS);
  const [shown, show] = useState(false);
  const [asking, setAsking] = useState<string | null>(null);
  const tabs = useMemo(() => openTabs(state), [state]);
  const now = useRef({ state, tabs, shown });
  now.current = { state, tabs, shown };
  /** The content of each page opened so far, for another tab of it. */
  const contents = useRef(new Map<string, React.ReactNode>());
  /** The address a switch of tabs or Back / Forward is on its way to. */
  const expected = useRef<string | null>(null);

  const visit = useCallback((href: string, content: React.ReactNode) => {
    contents.current.set(pathOf(href), content);
    dispatch({ type: "visit", id: crypto.randomUUID(), href, content, back: expected.current === href });
    expected.current = null;
  }, []);
  const report = useCallback((id: string, r: TabReport) => dispatch({ type: "report", id, report: r }), []);

  // On another page, tabs with nothing typed in them go.
  useEffect(() => {
    expected.current = null;
    dispatch({ type: "settle", left: !kindOf(pathname) });
  }, [pathname]);
  useEffect(() => {
    const onBack = () => {
      expected.current = here();
    };
    // Before Next's own listener, which draws the page.
    window.addEventListener("popstate", onBack, true);
    return () => window.removeEventListener("popstate", onBack, true);
  }, []);

  const unsaved = tabs.some((t) => t.dirty);
  useEffect(() => {
    // The desktop app closes its window without asking anything, and a page that objects would only keep it open.
    if (!unsaved || "meno" in window) return;
    const onUnload = (e: BeforeUnloadEvent) => e.preventDefault();
    window.addEventListener("beforeunload", onUnload);
    return () => window.removeEventListener("beforeunload", onUnload);
  }, [unsaved]);

  /** The address bar to `href`, where a tab already is. */
  const follow = useCallback((href: string) => {
    if ((expected.current ?? here()) === href) return;
    expected.current = href;
    router.push(href);
  }, [router]);

  const activate = useCallback((id: string) => {
    const tab = now.current.tabs.find((t) => t.id === id);
    if (!tab) return;
    dispatch({ type: "activate", id });
    follow(tab.href);
  }, [follow]);

  const open = useCallback((path: string) => {
    const href = tabHref(path);
    if (now.current.tabs.length >= MAX_TABS) return void toast.info(`${MAX_TABS} tabs are open. Close one first.`);
    const content = contents.current.get(href);
    if (content === undefined) return router.push(href);
    dispatch({ type: "add", id: crypto.randomUUID(), href, content });
    follow(href);
  }, [router, follow]);

  const closeNow = useCallback((id: string) => {
    const { tabs: all, shown: onPage, state: s } = now.current;
    const at = all.findIndex((t) => t.id === id);
    const tab = all[at];
    if (!tab) return;
    if (!onPage || s.activeId !== id) return dispatch({ type: "close", id });
    const next = all[at + 1] ?? all[at - 1];
    if (next) {
      dispatch({ type: "close", id, next: next.id });
      return follow(next.href);
    }
    dispatch({ type: "finish", id });
    router.push(tab.kind.home);
  }, [router, follow]);

  const close = useCallback((id: string) => {
    if (now.current.tabs.find((t) => t.id === id)?.dirty) setAsking(id);
    else closeNow(id);
  }, [closeNow]);

  const navigate = useCallback<WorkTabsValue["navigate"]>((id, how, href, options) => {
    const { tabs: all, shown: onPage, state: s } = now.current;
    const tab = all.find((t) => t.id === id);
    if (!tab) return router[how](href, options);
    const to = tabHref(href);
    const inFront = onPage && s.activeId === id;
    if (pathOf(to) === pathOf(tab.href)) {
      dispatch({ type: "move", id, href: to });
      if (!inFront) return;
      expected.current = to;
      return router[how](href, options);
    }
    const stays = tab.kind.stays || kindOf(to);
    if (!inFront) {
      // It finished behind another tab: that one stays on the screen.
      if (!stays) dispatch({ type: "close", id });
      return void toast.success(`${tabTitle(tab)} is done.`, { action: { label: "Open", onClick: () => router.push(href, options) } });
    }
    if (!stays) {
      // Back to its list means "done here": with more tabs open, the next one comes to the front, as in a browser.
      if (to === tab.kind.home && all.length > 1) return closeNow(id);
      dispatch({ type: "finish", id });
    }
    router[how](href, options);
  }, [router, closeNow]);

  useShortcut(SWITCH, (combo) => {
    if (listOpen()) return;
    const n = Number(combo.slice(-1));
    // As in a browser, 9 is the last tab however many there are.
    const tab = n === 9 ? tabs.at(-1) : tabs[n - 1];
    if (tab) activate(tab.id);
  }, tabs.length > 0 && shortcutKeys(SWITCH) !== "");
  const active = shown ? tabs.find((t) => t.id === state.activeId) : undefined;
  useShortcut("global.new-tab-of", () => active && open(active.kind.add ?? active.kind.path), Boolean(active));
  useShortcut("global.close-this-tab", () => active && close(active.id), Boolean(active) && asking === null);

  const value = useMemo<WorkTabsValue>(
    () => ({ tabs, panes: state.tabs, activeId: shown ? state.activeId : null, visit, show, report, activate, open, close, navigate }),
    [tabs, state, shown, visit, report, activate, open, close, navigate],
  );
  const closing = tabs.find((t) => t.id === asking);
  return (
    <WorkTabsContext.Provider value={value}>
      {children}
      <ConfirmDialog
        open={Boolean(closing)}
        onOpenChange={(o) => !o && setAsking(null)}
        title={closing ? `Close ${tabTitle(closing)}?` : ""}
        description={`${closing?.warning ? `${closing.warning} ` : ""}What you typed in this tab will be lost.`}
        confirmLabel="Close tab"
        cancelLabel="Keep it"
        tone="destructive"
        onConfirm={() => {
          setAsking(null);
          if (closing) closeNow(closing.id);
        }}
      />
    </WorkTabsContext.Provider>
  );
}
